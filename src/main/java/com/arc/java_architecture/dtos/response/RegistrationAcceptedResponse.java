package com.arc.java_architecture.dtos.response;

import java.util.UUID;

public record RegistrationAcceptedResponse(UUID sagaId, Long userId, String status) {
}
