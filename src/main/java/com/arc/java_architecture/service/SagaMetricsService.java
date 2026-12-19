package com.arc.java_architecture.service;

import com.arc.java_architecture.saga.OnboardingStatus;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
public class SagaMetricsService {

    private final MeterRegistry meterRegistry;

    public SagaMetricsService(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Async("applicationTaskExecutor")
    public void recordTransition(OnboardingStatus status) {
        meterRegistry.counter("user.onboarding.saga.transitions", "status", status.name()).increment();
    }
}
