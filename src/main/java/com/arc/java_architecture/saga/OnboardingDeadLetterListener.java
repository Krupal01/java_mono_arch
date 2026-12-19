package com.arc.java_architecture.saga;

import com.arc.java_architecture.service.UserOnboardingSagaService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class OnboardingDeadLetterListener {

    private final OnboardingMessageCodec messageCodec;
    private final UserOnboardingSagaService sagaService;

    public OnboardingDeadLetterListener(
            OnboardingMessageCodec messageCodec,
            UserOnboardingSagaService sagaService) {
        this.messageCodec = messageCodec;
        this.sagaService = sagaService;
    }

    @KafkaListener(
            topics = "${app.kafka.topics.commands}.DLT",
            groupId = "onboarding-command-dead-letters")
    public void handleFailedCommand(String payload) {
        OnboardingCommand command = messageCodec.decodeCommand(payload);
        OnboardingEvent.Type failureType = switch (command.type()) {
            case CREATE_PROFILE -> OnboardingEvent.Type.PROFILE_CREATION_FAILED;
            case SEND_WELCOME_NOTIFICATION -> OnboardingEvent.Type.WELCOME_NOTIFICATION_FAILED;
            case DELETE_PROFILE -> OnboardingEvent.Type.PROFILE_DELETION_FAILED;
        };
        log.error("Onboarding command {} exhausted Kafka retries for saga {}", command.type(), command.sagaId());
        sagaService.enqueueEvent(new OnboardingEvent(
                command.sagaId(),
                command.userId(),
                failureType,
                "Onboarding command failed after retries"));
    }

    @KafkaListener(
            topics = "${app.kafka.topics.events}.DLT",
            groupId = "onboarding-event-dead-letters")
    public void handleFailedEvent(String payload) {
        log.error("Onboarding result could not be processed and was moved to the DLT: {}", payload);
    }
}
