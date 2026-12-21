
package com.neversolvetwice.identity.service;

import com.neversolvetwice.identity.dto.LoginRequest;
import com.neversolvetwice.identity.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class AuthenticationServiceTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private JwtTokenService jwtTokenService;
    private RefreshTokenService refreshTokenService;
    private LoginAttemptService loginAttemptService;
    private AuthenticationService authenticationService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        jwtTokenService = mock(JwtTokenService.class);
        refreshTokenService = mock(RefreshTokenService.class);
        loginAttemptService = mock(LoginAttemptService.class);

        when(passwordEncoder.encode(anyString()))
                .thenReturn("dummy-argon2-hash");

        authenticationService = new AuthenticationService(
                userRepository,
                passwordEncoder,
                jwtTokenService,
                refreshTokenService,
                loginAttemptService);
    }

    @Test
    void unknownEmailShouldReturnUnauthorized() {

        LoginRequest request = new LoginRequest(
                "unknown@example.com",
                "SomePassword123!");

        String clientIp = "127.0.0.1";

        when(userRepository.findByEmail("unknown@example.com"))
                .thenReturn(Optional.empty());

        when(passwordEncoder.matches(
                request.password(),
                "dummy-argon2-hash")).thenReturn(false);

        assertThatThrownBy(() -> authenticationService.login(request, clientIp))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(exception -> {
                    ResponseStatusException responseException = (ResponseStatusException) exception;

                    assertThat(responseException.getStatusCode())
                            .isEqualTo(HttpStatus.UNAUTHORIZED);

                    assertThat(responseException.getReason())
                            .isEqualTo("Invalid email or password.");
                });

        verify(loginAttemptService)
                .checkAllowed("unknown@example.com", clientIp);

        verify(passwordEncoder)
                .matches(request.password(), "dummy-argon2-hash");

        verify(loginAttemptService)
                .recordFailure("unknown@example.com", clientIp);

        verifyNoInteractions(jwtTokenService, refreshTokenService);
    }
}
