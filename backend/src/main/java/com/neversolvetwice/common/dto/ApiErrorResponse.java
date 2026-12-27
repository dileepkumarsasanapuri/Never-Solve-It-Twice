package com.neversolvetwice.common.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiErrorResponse(
                String code,
                String message,
                String correlationId,
                Map<String, String> fieldErrors,
                Map<String, Object> details) {
}