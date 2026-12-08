package com.jobtracker.service;

import com.jobtracker.dto.*;
import com.jobtracker.entity.EmailChangeToken;
import com.jobtracker.entity.PasswordResetToken;
import com.jobtracker.entity.User;
import com.jobtracker.enums.UserRole;
import com.jobtracker.exception.TooManyRequestsException;
import com.jobtracker.repository.EmailChangeTokenRepository;
import com.jobtracker.repository.PasswordResetTokenRepository;
import com.jobtracker.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountMaintenanceService {
    private static final int REQUEST_LIMIT = 5;
    private static final int CONFIRMATION_LIMIT = 15;
    private static final Logger logger = LoggerFactory.getLogger(AccountMaintenanceService.class);
    private final UserRepository users;
    private final PasswordResetTokenRepository resetTokens;
    private final EmailChangeTokenRepository emailTokens;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwt;
    private final EmailSender emailSender;
    private final SlidingWindowRateLimiter rateLimiter;
    private final String frontendUrl;
    private final SecureRandom random = new SecureRandom();

    public AccountMaintenanceService(
            UserRepository users,
            PasswordResetTokenRepository resetTokens,
            EmailChangeTokenRepository emailTokens,
            PasswordEncoder passwordEncoder,
            JwtService jwt,
            EmailSender emailSender,
            SlidingWindowRateLimiter rateLimiter,
            @Value("${app.frontend-url:http://localhost:4200}") String frontendUrl) {
        this.users = users;
        this.resetTokens = resetTokens;
        this.emailTokens = emailTokens;
        this.passwordEncoder = passwordEncoder;
        this.jwt = jwt;
        this.emailSender = emailSender;
        this.rateLimiter = rateLimiter;
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
    }

    @Transactional
    public void requestPasswordReset(PasswordResetRequest request, String sourceAddress) {
        String email = request.email().trim().toLowerCase();
        if (!rateLimiter.allow(rateKey("password-request", sourceAddress), REQUEST_LIMIT, 3600)) {
            throw new TooManyRequestsException("Muitas solicitações. Tente novamente mais tarde.");
        }

        users.findByEmailIgnoreCase(email)
                .ifPresent(
                        user -> {
                            if (user.isPendingDeletion()) {
                                return;
                            }
                            LocalDateTime since = LocalDateTime.now().minusHours(1);
                            if (resetTokens.countByUserIdAndCreatedAtAfter(user.getId(), since)
                                    >= REQUEST_LIMIT) {
                                return;
                            }
                            String token = newToken();
                            PasswordResetToken record =
                                    new PasswordResetToken(
                                            user, hash(token), LocalDateTime.now().plusMinutes(30));
                            resetTokens.saveAndFlush(record);
                            try {
                                sendWithRetry(
                                        user.getEmail(),
                                        "Recuperação de senha",
                                        "Redefina sua senha pelo link: "
                                                + frontendUrl
                                                + "/redefinir-senha?token="
                                                + token);
                            } catch (MailException exception) {
                                record.use();
                                logger.warn("Password recovery email delivery failed.");
                            }
                        });
    }

    @Transactional
    public void confirmPasswordReset(PasswordResetConfirmRequest request, String sourceAddress) {
        enforceConfirmationLimit("password-confirmation", sourceAddress);
        PasswordResetToken token =
                resetTokens
                        .findByTokenHashForUpdate(hash(request.token()))
                        .orElseThrow(
                                () ->
                                        new IllegalArgumentException(
                                                "Token inválido ou já utilizado."));
        if (token.getUsedAt() != null) {
            throw new IllegalArgumentException("Token inválido ou já utilizado.");
        }
        if (!token.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException("Token expirado.");
        }

        User user = token.getUser();
        user.updatePassword(passwordEncoder.encode(request.newPassword()));
        token.use();
        resetTokens.findByUserIdAndUsedAtIsNull(user.getId()).stream()
                .filter(other -> other != token)
                .forEach(other -> other.use());
    }

    @Transactional
    public AuthUserResponse updateName(NameUpdateRequest request, String email) {
        User user = users.findByEmailIgnoreCase(email).orElseThrow();
        user.updateName(request.name().trim());
        return userResponse(user);
    }

    @Transactional
    public PasswordChangeResponse changePassword(PasswordChangeRequest request, String email) {
        User user = users.findByEmailIgnoreCase(email).orElseThrow();
        enforceConfirmationLimit("password-change", user.getId().toString());
        if (!passwordEncoder.matches(request.currentPassword(), user.getPassword())) {
            throw new IllegalArgumentException("A senha atual está incorreta.");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPassword())) {
            throw new IllegalArgumentException("Informe uma senha diferente da atual.");
        }
        user.updatePassword(passwordEncoder.encode(request.newPassword()));
        resetTokens.findByUserIdAndUsedAtIsNull(user.getId()).forEach(PasswordResetToken::use);
        return new PasswordChangeResponse("Senha alterada com sucesso.", jwt.generate(user));
    }

    @Transactional
    public void requestEmailChange(EmailChangeRequest request, String currentEmail) {
        User user = users.findByEmailIgnoreCase(currentEmail).orElseThrow();
        String newEmail = request.email().trim().toLowerCase();
        if (newEmail.equalsIgnoreCase(user.getEmail())) {
            throw new IllegalArgumentException("Informe um e-mail diferente do atual.");
        }
        if (users.findByEmailIgnoreCase(newEmail).isPresent()) {
            throw new IllegalStateException("E-mail já cadastrado.");
        }
        if (emailTokens.countByUserIdAndCreatedAtAfter(
                        user.getId(), LocalDateTime.now().minusHours(1))
                >= REQUEST_LIMIT) {
            throw new TooManyRequestsException("Muitas solicitações. Tente novamente mais tarde.");
        }

        String token = newToken();
        emailTokens.save(
                new EmailChangeToken(
                        user, newEmail, hash(token), LocalDateTime.now().plusMinutes(30)));
        sendWithRetry(
                newEmail,
                "Confirmação de alteração de e-mail",
                "Confirme o novo e-mail pelo link: "
                        + frontendUrl
                        + "/confirmar-email?token="
                        + token);
    }

    @Transactional
    public AuthUserResponse confirmEmailChange(
            EmailChangeConfirmRequest request, String sourceAddress) {
        enforceConfirmationLimit("email-confirmation", sourceAddress);
        EmailChangeToken token =
                emailTokens
                        .findByTokenHashForUpdate(hash(request.token()))
                        .orElseThrow(
                                () ->
                                        new IllegalArgumentException(
                                                "Token inválido ou já utilizado."));
        if (token.getUsedAt() != null) {
            throw new IllegalArgumentException("Token inválido ou já utilizado.");
        }
        if (!token.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException("Token expirado.");
        }
        if (users.findByEmailIgnoreCase(token.getNewEmail()).isPresent()) {
            throw new IllegalStateException("E-mail já cadastrado.");
        }

        User user = token.getUser();
        user.updateEmail(token.getNewEmail());
        token.use();
        emailTokens.findByUserIdAndUsedAtIsNull(user.getId()).stream()
                .filter(other -> other != token)
                .forEach(other -> other.use());
        return userResponse(user);
    }

    @Transactional
    public void requestAccountDeletion(AccountDeletionRequest request, String email) {
        User user = users.findByEmailIgnoreCase(email).orElseThrow();
        enforceConfirmationLimit("account-deletion", user.getId().toString());
        if (!"EXCLUIR".equals(request.confirmation())) {
            throw new IllegalArgumentException(
                    "Digite EXCLUIR para confirmar a exclusão da conta.");
        }
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new IllegalArgumentException("A senha atual está incorreta.");
        }
        if (user.isPendingDeletion()) {
            throw new IllegalStateException("A exclusão desta conta já foi solicitada.");
        }
        if (user.getRole() == UserRole.SUPER_ADMIN
                && users.countByRoleAndDeletionRequestedAtIsNull(UserRole.SUPER_ADMIN) <= 1) {
            throw new IllegalStateException("Não é possível excluir o único superadmin ativo.");
        }
        String token = newToken();
        user.requestDeletion(hash(token), LocalDateTime.now());
        resetTokens.findByUserIdAndUsedAtIsNull(user.getId()).forEach(PasswordResetToken::use);
        emailTokens.findByUserIdAndUsedAtIsNull(user.getId()).forEach(EmailChangeToken::use);
        sendWithRetry(
                user.getEmail(),
                "Exclusão de conta agendada",
                "Sua conta será excluída em "
                        + RetentionPolicy.ACCOUNT_GRACE_DAYS
                        + " dias. Para cancelar, use o link: "
                        + frontendUrl
                        + "/cancelar-exclusao?token="
                        + token);
    }

    @Transactional
    public void cancelAccountDeletion(AccountDeletionCancelRequest request, String sourceAddress) {
        enforceConfirmationLimit("account-deletion-cancel", sourceAddress);
        User user =
                users.findByDeletionCancelHash(hash(request.token()))
                        .orElseThrow(
                                () ->
                                        new IllegalArgumentException(
                                                "Token inválido ou já utilizado."));
        if (!user.getDeletionRequestedAt()
                .isAfter(LocalDateTime.now().minusDays(RetentionPolicy.ACCOUNT_GRACE_DAYS))) {
            throw new IllegalArgumentException("O prazo para cancelar a exclusão terminou.");
        }
        user.cancelDeletion();
    }

    private AuthUserResponse userResponse(User user) {
        return new AuthUserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole().name(),
                user.getProfileImage());
    }

    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private void enforceConfirmationLimit(String operation, String sourceAddress) {
        if (!rateLimiter.allow(rateKey(operation, sourceAddress), CONFIRMATION_LIMIT, 3600)) {
            throw new TooManyRequestsException("Muitas tentativas. Tente novamente mais tarde.");
        }
    }

    private void sendWithRetry(String to, String subject, String text) {
        MailException lastFailure = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                emailSender.send(to, subject, text);
                return;
            } catch (MailException exception) {
                lastFailure = exception;
                if (attempt < 3) {
                    try {
                        Thread.sleep(100L * attempt);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(
                                "O envio do e-mail foi interrompido.", interrupted);
                    }
                }
            }
        }
        throw lastFailure;
    }

    private String rateKey(String operation, String sourceAddress) {
        return hash(operation + ":" + sourceAddress);
    }

    private String hash(String token) {
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder();
            for (byte value : digest) result.append(String.format("%02x", value));
            return result.toString();
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Não foi possível proteger o token.");
        }
    }
}
