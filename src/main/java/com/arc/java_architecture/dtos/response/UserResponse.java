package com.arc.java_architecture.dtos.response;

import java.time.Instant;

public record UserResponse(Long id, String firstName, String lastName, String email, Instant createdAt) {
}
