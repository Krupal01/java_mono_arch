package com.arc.java_architecture.dtos.response;

import com.arc.java_architecture.repository.entity.UserStatus;
import java.time.Instant;
import java.io.Serializable;

public record UserResponse(
        Long id,
        String firstName,
        String lastName,
        String email,
        UserStatus status,
        Instant createdAt) implements Serializable {
}
