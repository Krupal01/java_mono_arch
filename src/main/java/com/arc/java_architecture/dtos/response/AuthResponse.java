package com.arc.java_architecture.dtos.response;

public record AuthResponse(String accessToken, String tokenType, long expiresIn, UserResponse user) {
}
