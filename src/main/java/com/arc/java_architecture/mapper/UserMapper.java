package com.arc.java_architecture.mapper;

import com.arc.java_architecture.dtos.response.UserResponse;
import com.arc.java_architecture.repository.entity.User;
import org.springframework.stereotype.Component;

@Component
public class UserMapper {

    public UserResponse toResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getFirstName(),
                user.getLastName(),
                user.getEmail(),
                user.getStatus(),
                user.getCreatedAt());
    }
}
