package com.arc.java_architecture.repository;

import com.arc.java_architecture.repository.entity.UserProfile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserProfileRepository extends JpaRepository<UserProfile, Long> {
}
