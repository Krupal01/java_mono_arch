package com.arc.java_architecture.saga;

import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class OnboardingMessageCodec {

    private final ObjectMapper objectMapper;

    public OnboardingMessageCodec(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String encode(Object message) {
        return objectMapper.writeValueAsString(message);
    }

    public OnboardingCommand decodeCommand(String payload) {
        return objectMapper.readValue(payload, OnboardingCommand.class);
    }

    public OnboardingEvent decodeEvent(String payload) {
        return objectMapper.readValue(payload, OnboardingEvent.class);
    }
}
