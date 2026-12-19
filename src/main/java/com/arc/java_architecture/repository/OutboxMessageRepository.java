package com.arc.java_architecture.repository;

import com.arc.java_architecture.repository.entity.OutboxMessage;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface OutboxMessageRepository extends JpaRepository<OutboxMessage, UUID> {

    @Query(value = """
            SELECT * FROM saga_outbox
            WHERE published_at IS NULL
            ORDER BY created_at
            LIMIT 50
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxMessage> lockPendingMessages();

    @Modifying
    @Transactional
    @Query("delete from OutboxMessage message where message.sagaId = :sagaId")
    void deleteBySagaId(@Param("sagaId") UUID sagaId);
}
