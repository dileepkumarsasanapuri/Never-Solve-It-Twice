package com.neversolvetwice.identity.dto;

import java.util.UUID;

public record RegistrationResponse(
                UUID id,
                String email,
                String displayName,
                String status) {
}