package com.arc.java_architecture.saga;

import com.arc.java_architecture.repository.OutboxMessageRepository;
import com.arc.java_architecture.repository.entity.OutboxMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class NotificationSagaParticipant {

    private final NotificationQueueService notificationQueueService;
    private final OutboxMessageRepository outboxRepository;
    private final OnboardingMessageCodec messageCodec;
    private final String eventTopic;

    public NotificationSagaParticipant(
            NotificationQueueService notificationQueueService,
            OutboxMessageRepository outboxRepository,
            OnboardingMessageCodec messageCodec,
            @Value("${app.kafka.topics.events}") String eventTopic) {
        this.notificationQueueService = notificationQueueService;
        this.outboxRepository = outboxRepository;
        this.messageCodec = messageCodec;
        this.eventTopic = eventTopic;
    }

    @KafkaListener(topics = "${app.kafka.topics.commands}", groupId = "onboarding-notification-participant")
    @Transactional
    public void handleCommand(String payload) {
        OnboardingCommand command = messageCodec.decodeCommand(payload);
        if (command.type() != OnboardingCommand.Type.SEND_WELCOME_NOTIFICATION) {
            return;
        }

        OnboardingEvent event;
        try {
            notificationQueueService.enqueueWelcome(command.sagaId(), command.userId());
            event = new OnboardingEvent(
                    command.sagaId(), command.userId(), OnboardingEvent.Type.WELCOME_NOTIFICATION_SENT, null);
        } catch (NotificationDeliveryException exception) {
            event = new OnboardingEvent(
                    command.sagaId(),
                    command.userId(),
                    OnboardingEvent.Type.WELCOME_NOTIFICATION_FAILED,
                    exception.getMessage());
        }
        outboxRepository.save(new OutboxMessage(
                command.sagaId(),
                eventTopic,
                messageCodec.encode(event)));
    }
}
