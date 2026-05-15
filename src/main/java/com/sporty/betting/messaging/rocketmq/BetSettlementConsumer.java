package com.sporty.betting.messaging.rocketmq;

import com.sporty.betting.messaging.BetSettlementMessage;
import com.sporty.betting.messaging.Topics;
import com.sporty.betting.service.BetSettlementService;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
@RocketMQMessageListener(
        topic = Topics.BET_SETTLEMENTS,
        consumerGroup = "bet-settlement-consumer"
)
public class BetSettlementConsumer implements RocketMQListener<BetSettlementMessage> {

    private static final Logger log = LoggerFactory.getLogger(BetSettlementConsumer.class);

    private final BetSettlementService betSettlementService;

    public BetSettlementConsumer(BetSettlementService betSettlementService) {
        this.betSettlementService = betSettlementService;
    }

    @Override
    public void onMessage(BetSettlementMessage message) {
        log.info("Received bet settlement from RocketMQ: {}", message);
        // The service is idempotent (status check before update),
        // so RocketMQ at-least-once delivery is safe to handle here.
        betSettlementService.settleBet(message);
    }
}
