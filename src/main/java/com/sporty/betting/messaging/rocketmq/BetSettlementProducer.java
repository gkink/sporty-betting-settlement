package com.sporty.betting.messaging.rocketmq;

import com.sporty.betting.messaging.BetSettlementMessage;
import com.sporty.betting.messaging.Topics;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class BetSettlementProducer {

    private static final Logger log = LoggerFactory.getLogger(BetSettlementProducer.class);

    private final RocketMQTemplate rocketMQTemplate;

    public BetSettlementProducer(RocketMQTemplate rocketMQTemplate) {
        this.rocketMQTemplate = rocketMQTemplate;
    }

    public void publish(BetSettlementMessage message) {
        SendResult result = rocketMQTemplate.syncSend(Topics.BET_SETTLEMENTS, message);
        if (result.getSendStatus() != SendStatus.SEND_OK) {
            throw new IllegalStateException(
                    "RocketMQ send not OK for betId=" + message.betId()
                            + ": " + result.getSendStatus());
        }
        log.info("Published bet settlement to RocketMQ topic '{}' msgId={}: {}",
                Topics.BET_SETTLEMENTS, result.getMsgId(), message);
    }
}
