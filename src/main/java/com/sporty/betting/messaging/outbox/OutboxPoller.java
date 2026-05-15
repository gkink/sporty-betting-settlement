package com.sporty.betting.messaging.outbox;

import com.sporty.betting.domain.OutboxEvent;
import com.sporty.betting.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Component
public class OutboxPoller {

    private static final Logger log = LoggerFactory.getLogger(OutboxPoller.class);

    private final OutboxEventRepository outboxRepository;
    private final OutboxKafkaPublisher publisher;
    private final int batchSize;

    public OutboxPoller(OutboxEventRepository outboxRepository,
                        OutboxKafkaPublisher publisher,
                        @Value("${app.outbox.batch-size:20}") int batchSize) {
        this.outboxRepository = outboxRepository;
        this.publisher = publisher;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:500}")
    @Transactional
    public void drain() {
        List<OutboxEvent> batch = outboxRepository.lockUnpublishedBatch(batchSize);
        if (batch.isEmpty()) {
            return;
        }
        log.debug("Outbox: draining {} event(s)", batch.size());

        Instant now = Instant.now();
        for (OutboxEvent event : batch) {
            try {
                publisher.publish(event.getTopic(), event.getAggregateId(), event.getPayload());
                event.markPublished(now);
            } catch (OutboxPublishException e) {
                log.error("Outbox: failed id={} topic={} aggregateId={}",
                        event.getId(), event.getTopic(), event.getAggregateId(), e);
            }
        }
    }
}
