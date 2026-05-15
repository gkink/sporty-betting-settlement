package com.sporty.betting.messaging;

import java.math.BigDecimal;

public record BetSettlementMessage(
        String betId,
        String userId,
        String eventId,
        String eventMarketId,
        String winningSelectionId,
        boolean won,
        BigDecimal betAmount
) {}
