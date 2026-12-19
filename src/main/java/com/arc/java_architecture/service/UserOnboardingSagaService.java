package com.arc.java_architecture.service;

import com.arc.java_architecture.dtos.request.RegisterRequest;
import com.arc.java_architecture.dtos.response.OnboardingStatusResponse;
import com.arc.java_architecture.dtos.response.RegistrationAcceptedResponse;
import com.arc.java_architecture.exception.EmailAlreadyRegisteredException;
import com.arc.java_architecture.exception.InvalidPasswordException;
import com.arc.java_architecture.exception.OnboardingSagaNotFoundException;
import com.arc.java_architecture.repository.OnboardingSagaRepository;
import com.arc.java_architecture.repository.OutboxMessageRepository;
import com.arc.java_architecture.repository.UserRepository;
import com.arc.java_architecture.repository.entity.OnboardingSaga;
import com.arc.java_architecture.repository.entity.OutboxMessage;
import com.arc.java_architecture.repository.entity.User;
import com.arc.java_architecture.repository.entity.UserStatus;
import com.arc.java_architecture.saga.OnboardingCommand;
import com.arc.java_architecture.saga.OnboardingEvent;
import com.arc.java_architecture.saga.OnboardingMessageCodec;
import com.arc.java_architecture.saga.OnboardingStatus;
import com.arc.java_architecture.saga.OnboardingStep;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserOnboardingSagaService {

    private final UserRepository userRepository;
    private final OnboardingSagaRepository sagaRepository;
    private final OutboxMessageRepository outboxRepository;
    private final OnboardingMessageCodec messageCodec;
    private final SagaMetricsService sagaMetricsService;
    private final PasswordEncoder passwordEncoder;
    private final String commandTopic;
    private final String eventTopic;

    public UserOnboardingSagaService(
            UserRepository userRepository,
            OnboardingSagaRepository sagaRepository,
            OutboxMessageRepository outboxRepository,
            OnboardingMessageCodec messageCodec,
            SagaMetricsService sagaMetricsService,
            PasswordEncoder passwordEncoder,
            @Value("${app.kafka.topics.commands}") String commandTopic,
            @Value("${app.kafka.topics.events}") String eventTopic) {
        this.userRepository = userRepository;
        this.sagaRepository = sagaRepository;
        this.outboxRepository = outboxRepository;
        this.messageCodec = messageCodec;
        this.sagaMetricsService = sagaMetricsService;
        this.passwordEncoder = passwordEncoder;
        this.commandTopic = commandTopic;
        this.eventTopic = eventTopic;
    }

    @Transactional
    public RegistrationAcceptedResponse start(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new EmailAlreadyRegisteredException();
        }
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new InvalidPasswordException();
        }

        User user = new User(
                request.firstName().trim(),
                request.lastName().trim(),
                email,
                passwordEncoder.encode(request.password()),
                UserStatus.PENDING);
        try {
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            throw new EmailAlreadyRegisteredException();
        }

        UUID sagaId = UUID.randomUUID();
        OnboardingSaga saga = sagaRepository.save(new OnboardingSaga(sagaId, user.getId()));
        enqueueCommand(saga, user.getId(), OnboardingCommand.Type.CREATE_PROFILE);
        return new RegistrationAcceptedResponse(saga.getId(), user.getId(), saga.getStatus().name());
    }

    @Transactional(readOnly = true)
    public OnboardingStatusResponse getStatus(UUID sagaId) {
        OnboardingSaga saga = sagaRepository.findById(sagaId)
                .orElseThrow(OnboardingSagaNotFoundException::new);
        return new OnboardingStatusResponse(
                saga.getId(),
                saga.getUserId(),
                saga.getStatus(),
                saga.getUpdatedAt());
    }

    @Transactional
    public void handle(OnboardingEvent event) {
        OnboardingSaga saga = sagaRepository.findById(event.sagaId())
                .orElseThrow(OnboardingSagaNotFoundException::new);

        switch (event.type()) {
            case PROFILE_CREATED -> {
                if (saga.getStatus() == OnboardingStatus.IN_PROGRESS
                        && saga.getStep() == OnboardingStep.CREATE_PROFILE) {
                    saga.queueWelcome();
                    enqueueCommand(saga, event.userId(), OnboardingCommand.Type.SEND_WELCOME_NOTIFICATION);
                }
            }
            case PROFILE_CREATION_FAILED -> beginCompensation(saga, event);
            case WELCOME_NOTIFICATION_SENT -> completeSaga(saga);
            case WELCOME_NOTIFICATION_FAILED -> beginCompensation(saga, event);
            case PROFILE_DELETED -> completeCompensation(saga);
            case PROFILE_DELETION_FAILED -> failCompensation(saga, event);
        }
    }

    private void completeSaga(OnboardingSaga saga) {
        if (saga.getStatus() != OnboardingStatus.IN_PROGRESS
                || saga.getStep() != OnboardingStep.QUEUE_WELCOME) {
            return;
        }
        User user = userRepository.findById(saga.getUserId()).orElseThrow();
        user.activate();
        saga.complete();
        sagaMetricsService.recordTransition(OnboardingStatus.COMPLETED);
    }

    private void beginCompensation(OnboardingSaga saga, OnboardingEvent event) {
        if (saga.getStatus() != OnboardingStatus.IN_PROGRESS) {
            return;
        }
        String reason = event.failureReason() == null ? "Onboarding step failed" : event.failureReason();
        saga.beginCompensation(reason);
        enqueueCommand(saga, event.userId(), OnboardingCommand.Type.DELETE_PROFILE);
    }

    private void completeCompensation(OnboardingSaga saga) {
        if (saga.getStatus() != OnboardingStatus.COMPENSATING) {
            return;
        }
        userRepository.deleteById(saga.getUserId());
        saga.markCompensated();
        sagaMetricsService.recordTransition(OnboardingStatus.COMPENSATED);
    }

    private void failCompensation(OnboardingSaga saga, OnboardingEvent event) {
        if (saga.getStatus() != OnboardingStatus.COMPENSATING) {
            return;
        }
        userRepository.findById(saga.getUserId()).ifPresent(User::markOnboardingFailed);
        saga.markFailed(event.failureReason() == null ? "Onboarding compensation failed" : event.failureReason());
        sagaMetricsService.recordTransition(OnboardingStatus.FAILED);
    }

    private void enqueueCommand(OnboardingSaga saga, Long userId, OnboardingCommand.Type type) {
        OnboardingCommand command = new OnboardingCommand(saga.getId(), userId, type);
        outboxRepository.save(new OutboxMessage(saga.getId(), commandTopic, messageCodec.encode(command)));
    }

    @Transactional
    public void enqueueEvent(OnboardingEvent event) {
        outboxRepository.save(new OutboxMessage(event.sagaId(), eventTopic, messageCodec.encode(event)));
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
