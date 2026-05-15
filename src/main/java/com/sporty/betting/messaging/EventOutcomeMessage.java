package com.sporty.betting.messaging;

public record EventOutcomeMessage(
        String eventId,
        String eventName,
        String eventWinnerId
) {}
