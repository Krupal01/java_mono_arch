package com.arc.java_architecture.saga;

import com.arc.java_architecture.repository.OutboxMessageRepository;
import com.arc.java_architecture.repository.UserProfileRepository;
import com.arc.java_architecture.repository.entity.OutboxMessage;
import com.arc.java_architecture.repository.entity.UserProfile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ProfileSagaParticipant {

    private final UserProfileRepository profileRepository;
    private final OutboxMessageRepository outboxRepository;
    private final OnboardingMessageCodec messageCodec;
    private final String eventTopic;

    public ProfileSagaParticipant(
            UserProfileRepository profileRepository,
            OutboxMessageRepository outboxRepository,
            OnboardingMessageCodec messageCodec,
            @Value("${app.kafka.topics.events}") String eventTopic) {
        this.profileRepository = profileRepository;
        this.outboxRepository = outboxRepository;
        this.messageCodec = messageCodec;
        this.eventTopic = eventTopic;
    }

    @KafkaListener(topics = "${app.kafka.topics.commands}", groupId = "onboarding-profile-participant")
    @Transactional
    public void handleCommand(String payload) {
        OnboardingCommand command = messageCodec.decodeCommand(payload);
        if (command.type() == OnboardingCommand.Type.CREATE_PROFILE) {
            profileRepository.findById(command.userId())
                    .orElseGet(() -> profileRepository.save(new UserProfile(command.userId())));
            record(command, OnboardingEvent.Type.PROFILE_CREATED);
        } else if (command.type() == OnboardingCommand.Type.DELETE_PROFILE) {
            profileRepository.findById(command.userId()).ifPresent(profileRepository::delete);
            record(command, OnboardingEvent.Type.PROFILE_DELETED);
        }
    }

    private void record(OnboardingCommand command, OnboardingEvent.Type type) {
        OnboardingEvent event = new OnboardingEvent(command.sagaId(), command.userId(), type, null);
        outboxRepository.save(new OutboxMessage(
                command.sagaId(),
                eventTopic,
                messageCodec.encode(event)));
    }
}
