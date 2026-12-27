package com.neversolvetwice.common.exception;

import com.neversolvetwice.common.dto.ApiErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

        private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

        @ExceptionHandler(MethodArgumentNotValidException.class)
        public ResponseEntity<ApiErrorResponse> handleValidationException(
                        MethodArgumentNotValidException exception,
                        HttpServletRequest request) {

                Map<String, String> fieldErrors = new LinkedHashMap<>();

                exception.getBindingResult()
                                .getFieldErrors()
                                .forEach(error -> fieldErrors.putIfAbsent(
                                                error.getField(),
                                                error.getDefaultMessage() != null
                                                                ? error.getDefaultMessage()
                                                                : "Invalid value."));

                return buildResponse(
                                HttpStatus.BAD_REQUEST,
                                "Request validation failed.",
                                fieldErrors);
        }

        @ExceptionHandler(HttpMessageNotReadableException.class)
        public ResponseEntity<ApiErrorResponse> handleUnreadableRequest(
                        HttpMessageNotReadableException exception,
                        HttpServletRequest request) {

                return buildResponse(
                                HttpStatus.BAD_REQUEST,
                                "Request body is missing, malformed, or contains invalid data.",
                                null);
        }

        @ExceptionHandler(ResponseStatusException.class)
        public ResponseEntity<ApiErrorResponse> handleResponseStatusException(
                        ResponseStatusException exception,
                        HttpServletRequest request) {

                String message = exception.getReason() != null
                                ? exception.getReason()
                                : "The request could not be completed.";

                return buildResponse(
                                exception.getStatusCode(),
                                message,
                                null);
        }

        @ExceptionHandler(DataIntegrityViolationException.class)
        public ResponseEntity<ApiErrorResponse> handleDataIntegrityViolation(
                        DataIntegrityViolationException exception,
                        HttpServletRequest request) {

                log.warn("Database constraint violation at {}", request.getRequestURI());

                return buildResponse(
                                HttpStatus.CONFLICT,
                                "The request conflicts with existing data.",
                                null);
        }

        @ExceptionHandler(Exception.class)
        public ResponseEntity<ApiErrorResponse> handleUnexpectedException(
                        Exception exception,
                        HttpServletRequest request) {

                log.error(
                                "Unexpected error while processing {}",
                                request.getRequestURI(),
                                exception);

                return buildResponse(
                                HttpStatus.INTERNAL_SERVER_ERROR,
                                "An unexpected error occurred.",
                                null);
        }

        private ResponseEntity<ApiErrorResponse> buildResponse(
                        HttpStatusCode status,
                        String message,
                        Map<String, String> fieldErrors) {

                HttpStatus resolvedStatus = HttpStatus.resolve(status.value());

                String code = resolvedStatus != null
                                ? resolvedStatus.name()
                                : "HTTP_ERROR";

                ApiErrorResponse response = new ApiErrorResponse(
                                code,
                                message,
                                MDC.get("correlationId"),
                                fieldErrors,
                                null);

                return ResponseEntity.status(status).body(response);
        }
}