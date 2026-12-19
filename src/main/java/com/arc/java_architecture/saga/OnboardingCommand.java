package com.arc.java_architecture.saga;

import java.util.UUID;

public record OnboardingCommand(UUID sagaId, Long userId, Type type) {

    public enum Type {
        CREATE_PROFILE,
        SEND_WELCOME_NOTIFICATION,
        DELETE_PROFILE
    }
}
