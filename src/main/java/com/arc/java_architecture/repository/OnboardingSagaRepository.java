package com.arc.java_architecture.repository;

import com.arc.java_architecture.repository.entity.OnboardingSaga;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OnboardingSagaRepository extends JpaRepository<OnboardingSaga, UUID> {

    List<OnboardingSaga> findAllByUserId(Long userId);
}
