package com.arc.java_architecture.saga;

import java.util.UUID;

public record OnboardingEvent(UUID sagaId, Long userId, Type type, String failureReason) {

    public enum Type {
        PROFILE_CREATED,
        PROFILE_CREATION_FAILED,
        WELCOME_NOTIFICATION_SENT,
        WELCOME_NOTIFICATION_FAILED,
        PROFILE_DELETED,
        PROFILE_DELETION_FAILED
    }
}
