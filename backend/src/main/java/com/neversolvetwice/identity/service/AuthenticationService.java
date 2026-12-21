
package com.neversolvetwice.identity.service;

import com.neversolvetwice.identity.dto.LoginRequest;
import com.neversolvetwice.identity.dto.LoginResponse;
import com.neversolvetwice.identity.entity.User;
import com.neversolvetwice.identity.entity.UserStatus;
import com.neversolvetwice.identity.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.util.UUID;

@Service
public class AuthenticationService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final RefreshTokenService refreshTokenService;
    private final LoginAttemptService loginAttemptService;
    private final String dummyPasswordHash;

    public AuthenticationService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService,
            RefreshTokenService refreshTokenService,
            LoginAttemptService loginAttemptService) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.refreshTokenService = refreshTokenService;
        this.loginAttemptService = loginAttemptService;

        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public LoginResponse login(LoginRequest request, String clientIp) {

        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);

        loginAttemptService.checkAllowed(normalizedEmail, clientIp);

        User user = userRepository.findByEmail(normalizedEmail)
                .orElse(null);

        if (user == null) {
            passwordEncoder.matches(
                    request.password(),
                    dummyPasswordHash);

            loginAttemptService.recordFailure(normalizedEmail, clientIp);
            throw invalidCredentials();
        }

        if (!passwordEncoder.matches(
                request.password(),
                user.getPasswordHash())) {

            loginAttemptService.recordFailure(normalizedEmail, clientIp);
            throw invalidCredentials();
        }

        if (user.getStatus() != UserStatus.ACTIVE) {
            loginAttemptService.recordFailure(normalizedEmail, clientIp);
            throw invalidCredentials();
        }

        IssuedAccessToken accessToken = jwtTokenService.generateAccessToken(user);

        RefreshTokenService.IssuedRefreshToken refreshToken = refreshTokenService.createInitialToken(user);

        loginAttemptService.recordSuccess(normalizedEmail, clientIp);

        return new LoginResponse(
                accessToken.token(),
                "Bearer",
                accessToken.expiresAt(),
                refreshToken.token(),
                refreshToken.expiresAt());
    }

    private ResponseStatusException invalidCredentials() {
        return new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Invalid email or password.");
    }
}
