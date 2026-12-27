
package com.neversolvetwice.common.exception;

import com.neversolvetwice.common.dto.ApiErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GlobalExceptionHandlerTest {

        private static final String CORRELATION_ID = "test-correlation-123";

        private GlobalExceptionHandler handler;
        private HttpServletRequest request;

        @BeforeEach
        void setUp() {
                handler = new GlobalExceptionHandler();

                request = mock(HttpServletRequest.class);
                when(request.getRequestURI()).thenReturn("/api/v1/auth/register");

                MDC.put("correlationId", CORRELATION_ID);
        }

        @AfterEach
        void tearDown() {
                MDC.clear();
        }

        @Test
        void shouldHandleResponseStatusException() {
                ResponseStatusException exception = new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "An account with this email already exists.");

                ResponseEntity<ApiErrorResponse> response = handler.handleResponseStatusException(exception, request);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().code()).isEqualTo("CONFLICT");
                assertThat(response.getBody().message())
                                .isEqualTo("An account with this email already exists.");
                assertThat(response.getBody().correlationId())
                                .isEqualTo(CORRELATION_ID);
                assertThat(response.getBody().fieldErrors()).isNull();
                assertThat(response.getBody().details()).isNull();
        }

        @Test
        void shouldHandleValidationErrors() {
                BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "request");

                bindingResult.addError(
                                new FieldError("request", "email", "Email is required."));

                bindingResult.addError(
                                new FieldError("request", "email", "Email must be valid."));

                MethodArgumentNotValidException exception = new MethodArgumentNotValidException(null, bindingResult);

                ResponseEntity<ApiErrorResponse> response = handler.handleValidationException(exception, request);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().code()).isEqualTo("BAD_REQUEST");
                assertThat(response.getBody().message())
                                .isEqualTo("Request validation failed.");
                assertThat(response.getBody().correlationId())
                                .isEqualTo(CORRELATION_ID);
                assertThat(response.getBody().fieldErrors())
                                .containsExactly(Map.entry("email", "Email is required."));
                assertThat(response.getBody().details()).isNull();
        }

        @Test
        void shouldHandleDatabaseConstraintViolation() {
                DataIntegrityViolationException exception = new DataIntegrityViolationException(
                                "Sensitive database details");

                ResponseEntity<ApiErrorResponse> response = handler.handleDataIntegrityViolation(exception, request);

                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().code()).isEqualTo("CONFLICT");
                assertThat(response.getBody().message())
                                .isEqualTo("The request conflicts with existing data.");
                assertThat(response.getBody().message())
                                .doesNotContain("Sensitive database details");
                assertThat(response.getBody().correlationId())
                                .isEqualTo(CORRELATION_ID);
        }

        @Test
        void shouldHideUnexpectedExceptionDetails() {
                Exception exception = new RuntimeException("Internal implementation details");

                ResponseEntity<ApiErrorResponse> response = handler.handleUnexpectedException(exception, request);

                assertThat(response.getStatusCode())
                                .isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().code())
                                .isEqualTo("INTERNAL_SERVER_ERROR");
                assertThat(response.getBody().message())
                                .isEqualTo("An unexpected error occurred.");
                assertThat(response.getBody().message())
                                .doesNotContain("Internal implementation details");
                assertThat(response.getBody().correlationId())
                                .isEqualTo(CORRELATION_ID);
        }
}
