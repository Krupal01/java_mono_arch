package com.arc.java_architecture.controller;

import com.arc.java_architecture.dtos.response.AuthResponse;
import com.arc.java_architecture.dtos.response.RegistrationAcceptedResponse;
import com.arc.java_architecture.dtos.request.LoginRequest;
import com.arc.java_architecture.dtos.request.RegisterRequest;
import com.arc.java_architecture.service.AuthService;
import com.arc.java_architecture.service.UserOnboardingSagaService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class AuthController {

    private final AuthService authService;
    private final UserOnboardingSagaService onboardingSagaService;

    public AuthController(AuthService authService, UserOnboardingSagaService onboardingSagaService) {
        this.authService = authService;
        this.onboardingSagaService = onboardingSagaService;
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RegistrationAcceptedResponse register(@Valid @RequestBody RegisterRequest request) {
        return onboardingSagaService.start(request);
    }

    @PostMapping("/auth/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

}
