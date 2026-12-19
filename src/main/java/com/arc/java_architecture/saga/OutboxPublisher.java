package com.arc.java_architecture.saga;

import com.arc.java_architecture.repository.OutboxMessageRepository;
import com.arc.java_architecture.repository.entity.OutboxMessage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
@Slf4j
public class OutboxPublisher {

    private final OutboxMessageRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    @Async("applicationTaskExecutor")
    @Scheduled(fixedDelayString = "${app.outbox.publish-interval}")
    @Transactional
    public void publishPending() {
        for (OutboxMessage message : outboxRepository.lockPendingMessages()) {
            try {
                kafkaTemplate.send(message.getTopic(), message.getSagaId().toString(), message.getPayload())
                        .get(10, TimeUnit.SECONDS);
                message.markPublished();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                message.recordFailure("Interrupted while publishing to Kafka");
                log.warn("Interrupted while publishing outbox message {}", message.getId(), exception);
                break;
            } catch (ExecutionException | TimeoutException exception) {
                message.recordFailure(exception.getMessage() == null
                        ? exception.getClass().getSimpleName()
                        : exception.getMessage());
                log.error("Failed to publish outbox message {}", message.getId(), exception);
            }
        }
    }
}
