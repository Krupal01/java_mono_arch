package com.arc.java_architecture.controller;

import com.arc.java_architecture.dtos.response.OnboardingStatusResponse;
import com.arc.java_architecture.service.UserOnboardingSagaService;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/onboarding")
public class OnboardingController {

    private final UserOnboardingSagaService onboardingSagaService;

    public OnboardingController(UserOnboardingSagaService onboardingSagaService) {
        this.onboardingSagaService = onboardingSagaService;
    }

    @GetMapping("/{sagaId}")
    public OnboardingStatusResponse getStatus(@PathVariable UUID sagaId) {
        return onboardingSagaService.getStatus(sagaId);
    }
}
