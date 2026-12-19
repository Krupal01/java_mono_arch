package com.arc.java_architecture.repository.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;

@Entity
@Table(name = "user_profiles")
@Getter
public class UserProfile {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected UserProfile() {
    }

    public UserProfile(Long userId) {
        this.userId = userId;
        this.createdAt = Instant.now();
    }
}
