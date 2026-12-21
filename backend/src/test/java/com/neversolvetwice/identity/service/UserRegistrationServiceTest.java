package com.neversolvetwice.identity.service;

import com.neversolvetwice.identity.dto.RegisterRequest;
import com.neversolvetwice.identity.dto.RegistrationResponse;
import com.neversolvetwice.identity.entity.User;
import com.neversolvetwice.identity.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserRegistrationServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserRegistrationService registrationService;

    @Test
    void registerShouldNormalizeEmailAndHashPassword() {

        RegisterRequest request = new RegisterRequest(
                "  Developer@Example.com  ",
                "StrongPassword123!",
                "Test Developer");

        when(userRepository.existsByEmail("developer@example.com"))
                .thenReturn(false);

        when(passwordEncoder.encode("StrongPassword123!"))
                .thenReturn("$argon2id$test-hash");

        when(userRepository.save(any(User.class)))
                .thenAnswer(invocation -> {
                    User user = invocation.getArgument(0);
                    ReflectionTestUtils.setField(
                            user, "id", UUID.randomUUID());
                    return user;
                });

        RegistrationResponse response = registrationService.register(request);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);

        verify(userRepository).save(userCaptor.capture());

        User savedUser = userCaptor.getValue();

        assertEquals("developer@example.com", savedUser.getEmail());
        assertEquals("$argon2id$test-hash", savedUser.getPasswordHash());
        assertNotEquals(
                "StrongPassword123!",
                savedUser.getPasswordHash());

        assertEquals("developer@example.com", response.email());
        assertEquals("Test Developer", response.displayName());
        assertEquals("ACTIVE", response.status());
        assertNotNull(response.id());

        verify(passwordEncoder).encode("StrongPassword123!");
    }

    @Test
    void registerShouldRejectDuplicateEmail() {

        RegisterRequest request = new RegisterRequest(
                "developer@example.com",
                "StrongPassword123!",
                "Test Developer");

        when(userRepository.existsByEmail("developer@example.com"))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> registrationService.register(request));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        verify(userRepository, never()).save(any(User.class));
        verify(passwordEncoder, never()).encode(any(String.class));
    }
}