package com.sporty.betting.messaging.kafka;

import com.sporty.betting.messaging.EventOutcomeMessage;
import com.sporty.betting.messaging.Topics;
import com.sporty.betting.service.BetSettlementService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class EventOutcomeConsumer {

    private static final Logger log = LoggerFactory.getLogger(EventOutcomeConsumer.class);

    private final BetSettlementService betSettlementService;

    public EventOutcomeConsumer(BetSettlementService betSettlementService) {
        this.betSettlementService = betSettlementService;
    }

    @KafkaListener(
            topics = Topics.EVENT_OUTCOMES,
            groupId = "${spring.kafka.consumer.group-id}"
    )
    public void onEventOutcome(EventOutcomeMessage message) {
        log.info("Received event outcome from Kafka: {}", message);
        try {
            betSettlementService.triggerSettlement(message);
        } catch (Exception ex) {
            log.error("Failed to process event outcome {}", message, ex);
            throw ex;
        }
    }
}
