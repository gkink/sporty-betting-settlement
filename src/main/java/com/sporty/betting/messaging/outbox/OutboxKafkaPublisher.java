package com.sporty.betting.messaging.outbox;

import org.apache.kafka.clients.producer.RecordMetadata;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
public class OutboxKafkaPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxKafkaPublisher.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final long publishTimeoutMs;

    public OutboxKafkaPublisher(KafkaTemplate<String, String> kafkaTemplate,
                                @Value("${app.outbox.publish-timeout-ms:5000}") long publishTimeoutMs) {
        this.kafkaTemplate = kafkaTemplate;
        this.publishTimeoutMs = publishTimeoutMs;
    }

    public void publish(String topic, String key, String payload) {
        try {
            SendResult<String, String> result = kafkaTemplate
                    .send(topic, key, payload)
                    .get(publishTimeoutMs, TimeUnit.MILLISECONDS);
            RecordMetadata md = result.getRecordMetadata();
            log.info("Outbox -> Kafka {}-{}@{} key={}", md.topic(), md.partition(), md.offset(), key);
        } catch (ExecutionException e) {
            throw new OutboxPublishException(
                    "Kafka send failed for topic=" + topic + " key=" + key, e.getCause());
        } catch (TimeoutException e) {
            throw new OutboxPublishException(
                    "Kafka send timed out after " + publishTimeoutMs + "ms for topic=" + topic + " key=" + key, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new OutboxPublishException("Interrupted while publishing to Kafka", e);
        }
    }
}