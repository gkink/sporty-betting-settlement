package com.sporty.betting.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "processed_event_outcomes")
public class ProcessedEventOutcome {

    @Id
    @Column(name = "event_id", length = 128)
    private String eventId;

    @Column(name = "event_winner_id", nullable = false, length = 128)
    private String eventWinnerId;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    protected ProcessedEventOutcome() {
    }

    public ProcessedEventOutcome(String eventId, String eventWinnerId, Instant processedAt) {
        this.eventId = eventId;
        this.eventWinnerId = eventWinnerId;
        this.processedAt = processedAt;
    }

    public String getEventId() { return eventId; }
    public String getEventWinnerId() { return eventWinnerId; }
    public Instant getProcessedAt() { return processedAt; }
}
