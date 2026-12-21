package com.neversolvetwice.identity.controller;

import com.neversolvetwice.identity.dto.RegisterRequest;
import com.neversolvetwice.identity.dto.RegistrationResponse;
import com.neversolvetwice.identity.service.AuthenticationService;
import com.neversolvetwice.identity.service.UserRegistrationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.neversolvetwice.identity.dto.AuthenticatedUserResponse;
import com.neversolvetwice.identity.dto.LoginRequest;
import com.neversolvetwice.identity.dto.LoginResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import java.util.UUID;

import com.neversolvetwice.identity.dto.RefreshRequest;
import com.neversolvetwice.identity.dto.RefreshResponse;
import com.neversolvetwice.identity.service.RefreshResult;
import com.neversolvetwice.identity.service.RefreshTokenService;
import org.springframework.web.server.ResponseStatusException;
import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final UserRegistrationService registrationService;
    private final AuthenticationService authenticationService;
    private final RefreshTokenService refreshTokenService;

    public AuthController(
            UserRegistrationService registrationService,
            AuthenticationService authenticationService,
            RefreshTokenService refreshTokenService) {
        this.registrationService = registrationService;
        this.authenticationService = authenticationService;
        this.refreshTokenService = refreshTokenService;
    }

    @PostMapping("/register")
    public ResponseEntity<RegistrationResponse> register(
            @Valid @RequestBody RegisterRequest request) {
        RegistrationResponse response = registrationService.register(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest) {

        return ResponseEntity.ok(
                authenticationService.login(
                        request,
                        servletRequest.getRemoteAddr()));
    }

    @GetMapping("/me")
    public ResponseEntity<AuthenticatedUserResponse> getCurrentUser(
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(
                new AuthenticatedUserResponse(
                        UUID.fromString(jwt.getSubject()),
                        true));
    }

    @PostMapping("/refresh")
    public ResponseEntity<RefreshResponse> refresh(
            @Valid @RequestBody RefreshRequest request) {

        RefreshResult result = refreshTokenService.rotate(request.refreshToken());

        if (result.reuseDetected() || result.response() == null) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid or expired refresh token.");
        }

        return ResponseEntity.ok(result.response());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @Valid @RequestBody RefreshRequest request) {

        refreshTokenService.logout(request.refreshToken());

        return ResponseEntity.noContent().build();
    }
}