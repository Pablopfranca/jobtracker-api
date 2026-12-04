package com.jobtracker.controller;

import com.jobtracker.dto.AuthLoginRequest;
import com.jobtracker.dto.AuthRegisterRequest;
import com.jobtracker.dto.AuthResponse;
import com.jobtracker.dto.AuthUserResponse;
import com.jobtracker.dto.EmailChangeConfirmRequest;
import com.jobtracker.dto.EmailChangeRequest;
import com.jobtracker.dto.NameUpdateRequest;
import com.jobtracker.dto.PasswordChangeRequest;
import com.jobtracker.dto.PasswordChangeResponse;
import com.jobtracker.dto.PasswordResetConfirmRequest;
import com.jobtracker.dto.PasswordResetRequest;
import com.jobtracker.dto.ProfileImageRequest;
import com.jobtracker.service.AccountMaintenanceService;
import com.jobtracker.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService service;
    private final AccountMaintenanceService accountMaintenance;

    public AuthController(AuthService service, AccountMaintenanceService accountMaintenance) {
        this.service = service;
        this.accountMaintenance = accountMaintenance;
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
}
