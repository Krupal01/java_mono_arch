package com.arc.java_architecture.saga;

import com.arc.java_architecture.service.UserOnboardingSagaService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class OnboardingResultListener {

    private final OnboardingMessageCodec messageCodec;
    private final UserOnboardingSagaService sagaService;

    public OnboardingResultListener(
            OnboardingMessageCodec messageCodec,
            UserOnboardingSagaService sagaService) {
        this.messageCodec = messageCodec;
        this.sagaService = sagaService;
    }

    @KafkaListener(topics = "${app.kafka.topics.events}", groupId = "onboarding-orchestrator")
    public void handleResult(String payload) {
        sagaService.handle(messageCodec.decodeEvent(payload));
    }
}
