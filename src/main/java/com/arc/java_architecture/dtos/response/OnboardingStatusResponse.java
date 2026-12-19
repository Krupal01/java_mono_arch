package com.arc.java_architecture.dtos.response;

import com.arc.java_architecture.saga.OnboardingStatus;
import java.time.Instant;
import java.util.UUID;

public record OnboardingStatusResponse(
        UUID sagaId,
        Long userId,
        OnboardingStatus status,
        Instant updatedAt) {
}
