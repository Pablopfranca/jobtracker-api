package com.jobtracker.controller;

import com.jobtracker.dto.AccountDeletionCancelRequest;
import com.jobtracker.dto.AccountDeletionRequest;
import com.jobtracker.dto.AuthLoginRequest;
import com.jobtracker.dto.AuthRegisterRequest;
import com.jobtracker.dto.AuthResponse;
import com.jobtracker.dto.AuthUserResponse;
import com.jobtracker.dto.EmailChangeConfirmRequest;
import com.jobtracker.dto.EmailChangeRequest;
import com.jobtracker.dto.NameUpdateRequest;
import com.jobtracker.dto.PasswordChangeRequest;
import com.jobtracker.dto.PasswordChangeResponse;
import com.jobtracker.dto.PasswordConfirmRequest;
import com.jobtracker.dto.PasswordResetConfirmRequest;
import com.jobtracker.dto.PasswordResetRequest;
import com.jobtracker.dto.ProfileImageRequest;
import com.jobtracker.service.AccountMaintenanceService;
import com.jobtracker.service.AuthService;
import com.jobtracker.service.PersonalDataExportService;
import com.jobtracker.service.RetentionPolicy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService service;
    private final AccountMaintenanceService accountMaintenance;
    private final PersonalDataExportService personalData;

    public AuthController(
            AuthService service,
            AccountMaintenanceService accountMaintenance,
            PersonalDataExportService personalData) {
        this.service = service;
        this.accountMaintenance = accountMaintenance;
        this.personalData = personalData;
    }

    @PostMapping("/register")
    ResponseEntity<AuthResponse> register(@Valid @RequestBody AuthRegisterRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.register(r));
    }

    @PostMapping("/login")
    AuthResponse login(@Valid @RequestBody AuthLoginRequest r) {
        return service.login(r);
    }

    @GetMapping("/me")
    AuthUserResponse me(Authentication a) {
        return service.me(a.getName());
    }

    @PutMapping("/me/profile-image")
    AuthUserResponse updateProfileImage(
            @Valid @RequestBody ProfileImageRequest request, Authentication authentication) {
        return service.updateProfileImage(request.image(), authentication.getName());
    }

    @PostMapping({"/password-reset/request", "/password/reset/request", "/forgot-password"})
    ResponseEntity<?> requestPasswordReset(
            @Valid @RequestBody PasswordResetRequest request, HttpServletRequest httpRequest) {
        accountMaintenance.requestPasswordReset(request, httpRequest.getRemoteAddr());
        return ResponseEntity.ok(
                java.util.Map.of(
                        "message",
                        "Se o e-mail estiver cadastrado, enviaremos instruções de recuperação."));
    }

    @PostMapping({"/password-reset/confirm", "/password/reset/confirm", "/forgot-password/confirm"})
    ResponseEntity<?> confirmPasswordReset(
            @Valid @RequestBody PasswordResetConfirmRequest request,
            HttpServletRequest httpRequest) {
        accountMaintenance.confirmPasswordReset(request, httpRequest.getRemoteAddr());
        return ResponseEntity.ok(java.util.Map.of("message", "Senha redefinida."));
    }

    @PutMapping({"/me/name", "/me"})
    AuthUserResponse updateName(
            @Valid @RequestBody NameUpdateRequest request, Authentication authentication) {
        return accountMaintenance.updateName(request, authentication.getName());
    }

    @PutMapping("/me/password")
    PasswordChangeResponse changePassword(
            @Valid @RequestBody PasswordChangeRequest request, Authentication authentication) {
        return accountMaintenance.changePassword(request, authentication.getName());
    }

    @PostMapping({"/me/email/request", "/me/email/change-request"})
    ResponseEntity<?> requestEmailChange(
            @Valid @RequestBody EmailChangeRequest request, Authentication authentication) {
        accountMaintenance.requestEmailChange(request, authentication.getName());
        return ResponseEntity.ok(
                java.util.Map.of("message", "Enviamos uma confirmação para o novo endereço."));
    }

    @PostMapping({"/me/email/confirm", "/me/email/change-confirm"})
    AuthUserResponse confirmEmailChange(
            @Valid @RequestBody EmailChangeConfirmRequest request, HttpServletRequest httpRequest) {
        return accountMaintenance.confirmEmailChange(request, httpRequest.getRemoteAddr());
    }

    @PostMapping("/me/export")
    ResponseEntity<byte[]> exportData(
            @Valid @RequestBody PasswordConfirmRequest request, Authentication authentication) {
        byte[] archive = personalData.export(request.password(), authentication.getName());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename("jobtracker-dados-" + LocalDate.now() + ".zip")
                                .build()
                                .toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(archive);
    }

    @DeleteMapping("/me")
    ResponseEntity<Map<String, String>> requestAccountDeletion(
            @Valid @RequestBody AccountDeletionRequest request, Authentication authentication) {
        accountMaintenance.requestAccountDeletion(request, authentication.getName());
        return ResponseEntity.accepted()
                .body(
                        Map.of(
                                "message",
                                "Exclusão agendada. Enviamos um link para cancelar em "
                                        + RetentionPolicy.ACCOUNT_GRACE_DAYS
                                        + " dias."));
    }

    @PostMapping("/me/deletion/cancel")
    ResponseEntity<Map<String, String>> cancelAccountDeletion(
            @Valid @RequestBody AccountDeletionCancelRequest request,
            HttpServletRequest httpRequest) {
        accountMaintenance.cancelAccountDeletion(request, httpRequest.getRemoteAddr());
        return ResponseEntity.ok(
                Map.of("message", "Exclusão cancelada. Você já pode entrar na sua conta."));
    }
}
