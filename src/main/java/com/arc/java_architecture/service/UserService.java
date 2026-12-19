package com.arc.java_architecture.service;

import com.arc.java_architecture.dtos.response.UserResponse;
import com.arc.java_architecture.exception.InvalidCredentialsException;
import com.arc.java_architecture.mapper.UserMapper;
import com.arc.java_architecture.repository.UserRepository;
import java.util.Locale;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;

    public UserService(UserRepository userRepository, UserMapper userMapper) {
        this.userRepository = userRepository;
        this.userMapper = userMapper;
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = "userProfiles", key = "#email")
    public UserResponse getByEmail(String email) {
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        return userRepository.findByEmail(normalizedEmail)
                .map(userMapper::toResponse)
                .orElseThrow(InvalidCredentialsException::new);
    }
}
