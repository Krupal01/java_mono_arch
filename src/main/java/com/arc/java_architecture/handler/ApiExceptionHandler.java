package com.arc.java_architecture.handler;

import com.arc.java_architecture.exception.EmailAlreadyRegisteredException;
import com.arc.java_architecture.exception.InvalidCredentialsException;
import com.arc.java_architecture.exception.InvalidPasswordException;
import com.arc.java_architecture.exception.OnboardingSagaNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(EmailAlreadyRegisteredException.class)
    ResponseEntity<ApiError> handleEmailAlreadyRegistered() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("Email is already registered"));
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    ResponseEntity<ApiError> handleInvalidCredentials() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ApiError("Invalid email or password"));
    }

    @ExceptionHandler(InvalidPasswordException.class)
    ResponseEntity<ApiError> handleInvalidPassword() {
        return ResponseEntity.badRequest().body(new ApiError("Password must be no more than 72 UTF-8 bytes"));
    }

    @ExceptionHandler(OnboardingSagaNotFoundException.class)
    ResponseEntity<ApiError> handleOnboardingSagaNotFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiError("Onboarding saga was not found"));
    }

    public record ApiError(String message) {
    }
}
