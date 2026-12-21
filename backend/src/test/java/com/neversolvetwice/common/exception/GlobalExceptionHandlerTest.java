package com.neversolvetwice.common.exception;

import com.neversolvetwice.common.dto.ApiErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler handler;
    private HttpServletRequest request;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler();

        request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/api/v1/auth/register");
    }

    @Test
    void shouldHandleResponseStatusException() {
        ResponseStatusException exception = new ResponseStatusException(
                HttpStatus.CONFLICT,
                "An account with this email already exists.");

        ResponseEntity<ApiErrorResponse> response = handler.handleResponseStatusException(exception, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().message())
                .isEqualTo("An account with this email already exists.");
        assertThat(response.getBody().path())
                .isEqualTo("/api/v1/auth/register");
    }

    @Test
    void shouldHandleDatabaseConstraintViolation() {
        DataIntegrityViolationException exception = new DataIntegrityViolationException("Sensitive database details");

        ResponseEntity<ApiErrorResponse> response = handler.handleDataIntegrityViolation(exception, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().message())
                .isEqualTo("The request conflicts with existing data.");
        assertThat(response.getBody().message())
                .doesNotContain("Sensitive database details");
    }

    @Test
    void shouldHideUnexpectedExceptionDetails() {
        Exception exception = new RuntimeException("Internal implementation details");

        ResponseEntity<ApiErrorResponse> response = handler.handleUnexpectedException(exception, request);

        assertThat(response.getStatusCode())
                .isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().message())
                .isEqualTo("An unexpected error occurred.");
        assertThat(response.getBody().message())
                .doesNotContain("Internal implementation details");
    }
}