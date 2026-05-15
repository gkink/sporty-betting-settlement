package com.sporty.betting.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sporty.betting.domain.OutboxEvent;
import com.sporty.betting.messaging.EventOutcomeMessage;
import com.sporty.betting.messaging.Topics;
import com.sporty.betting.repository.OutboxEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EventOutcomeService {

    private static final String AGGREGATE_TYPE = "EventOutcome";

    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public EventOutcomeService(OutboxEventRepository outboxRepository, ObjectMapper objectMapper) {
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void publishEventOutcome(EventOutcomeMessage message) {
        String payload;
        try {
            payload = objectMapper.writeValueAsString(message);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize event outcome", e);
        }
        outboxRepository.save(OutboxEvent.create(
                AGGREGATE_TYPE,
                message.eventId(),
                Topics.EVENT_OUTCOMES,
                payload
        ));
    }
}