package com.sporty.betting.service;

import com.sporty.betting.domain.Bet;
import com.sporty.betting.domain.BetStatus;
import com.sporty.betting.domain.ProcessedEventOutcome;
import com.sporty.betting.messaging.BetSettlementMessage;
import com.sporty.betting.messaging.EventOutcomeMessage;
import com.sporty.betting.messaging.rocketmq.BetSettlementProducer;
import com.sporty.betting.repository.BetRepository;
import com.sporty.betting.repository.ProcessedEventOutcomeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

@Service
public class BetSettlementService {

    private static final Logger log = LoggerFactory.getLogger(BetSettlementService.class);

    private final BetRepository betRepository;
    private final ProcessedEventOutcomeRepository processedRepository;
    private final BetSettlementProducer settlementProducer;

    public BetSettlementService(BetRepository betRepository,
                                ProcessedEventOutcomeRepository processedRepository,
                                BetSettlementProducer settlementProducer) {
        this.betRepository = betRepository;
        this.processedRepository = processedRepository;
        this.settlementProducer = settlementProducer;
    }

    @Transactional
    public void triggerSettlement(EventOutcomeMessage outcome) {
        if (processedRepository.existsById(outcome.eventId())) {
            log.info("Skipping already-processed event outcome eventId={}", outcome.eventId());
            return;
        }
        processedRepository.save(new ProcessedEventOutcome(
                outcome.eventId(), outcome.eventWinnerId(), Instant.now()));

        List<Bet> openBets = betRepository.findByEventIdAndStatus(outcome.eventId(), BetStatus.OPEN);
        log.info("Matched {} open bet(s) for eventId={}", openBets.size(), outcome.eventId());

        for (Bet bet : openBets) {
            boolean won = Objects.equals(bet.getEventWinnerId(), outcome.eventWinnerId());
            BetSettlementMessage settlement = new BetSettlementMessage(
                    bet.getBetId(),
                    bet.getUserId(),
                    bet.getEventId(),
                    bet.getEventMarketId(),
                    outcome.eventWinnerId(),
                    won,
                    bet.getBetAmount()
            );
            settlementProducer.publish(settlement);
        }
    }

    @Transactional
    public void settleBet(BetSettlementMessage message) {
        betRepository.findById(message.betId()).ifPresentOrElse(
                bet -> applySettlement(bet, message),
                () -> log.warn("Settlement received for unknown betId={}", message.betId())
        );
    }

    private void applySettlement(Bet bet, BetSettlementMessage message) {
        if (bet.getStatus() != BetStatus.OPEN) {
            log.warn("Skipping settlement for betId={} — already in status {}",
                    bet.getBetId(), bet.getStatus());
            return;
        }
        bet.setStatus(message.won() ? BetStatus.WON : BetStatus.LOST);
        bet.setSettledAt(Instant.now());
        betRepository.save(bet);
        log.info("Settled betId={} userId={} status={} amount={}",
                bet.getBetId(), bet.getUserId(), bet.getStatus(), bet.getBetAmount());
    }
}
