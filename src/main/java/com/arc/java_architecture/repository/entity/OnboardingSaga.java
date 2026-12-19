package com.arc.java_architecture.repository.entity;

import com.arc.java_architecture.saga.OnboardingStatus;
import com.arc.java_architecture.saga.OnboardingStep;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

@Entity
@Table(name = "user_onboarding_sagas")
@Getter
public class OnboardingSaga {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private OnboardingStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private OnboardingStep step;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected OnboardingSaga() {
    }

    public OnboardingSaga(UUID id, Long userId) {
        this.id = id;
        this.userId = userId;
        this.status = OnboardingStatus.IN_PROGRESS;
        this.step = OnboardingStep.CREATE_PROFILE;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public void queueWelcome() {
        this.step = OnboardingStep.QUEUE_WELCOME;
        this.updatedAt = Instant.now();
    }

    public void beginCompensation(String reason) {
        this.status = OnboardingStatus.COMPENSATING;
        this.step = OnboardingStep.DELETE_PROFILE;
        this.failureReason = reason;
        this.updatedAt = Instant.now();
    }

    public void complete() {
        this.status = OnboardingStatus.COMPLETED;
        this.step = OnboardingStep.COMPLETED;
        this.updatedAt = Instant.now();
    }

    public void markCompensated() {
        this.status = OnboardingStatus.COMPENSATED;
        this.updatedAt = Instant.now();
    }

    public void markFailed(String reason) {
        this.status = OnboardingStatus.FAILED;
        this.failureReason = reason;
        this.updatedAt = Instant.now();
    }
}
