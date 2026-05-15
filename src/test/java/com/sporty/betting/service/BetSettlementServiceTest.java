package com.sporty.betting.service;

import com.sporty.betting.domain.Bet;
import com.sporty.betting.domain.BetStatus;
import com.sporty.betting.messaging.BetSettlementMessage;
import com.sporty.betting.messaging.EventOutcomeMessage;
import com.sporty.betting.messaging.rocketmq.BetSettlementProducer;
import com.sporty.betting.repository.BetRepository;
import com.sporty.betting.repository.ProcessedEventOutcomeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BetSettlementServiceTest {

    @Mock
    private BetRepository betRepository;

    @Mock
    private ProcessedEventOutcomeRepository processedRepository;

    @Mock
    private BetSettlementProducer settlementProducer;

    @InjectMocks
    private BetSettlementService service;

    @Test
    void triggerSettlement_publishesOneSettlementPerOpenBetWithCorrectWonFlag() {
        Bet winning = bet("bet-1", "event-1", "winner-A");
        Bet losing = bet("bet-2", "event-1", "winner-B");
        when(betRepository.findByEventIdAndStatus("event-1", BetStatus.OPEN))
                .thenReturn(List.of(winning, losing));

        service.triggerSettlement(new EventOutcomeMessage("event-1", "Final", "winner-A"));

        ArgumentCaptor<BetSettlementMessage> captor = ArgumentCaptor.forClass(BetSettlementMessage.class);
        verify(settlementProducer, times(2)).publish(captor.capture());

        List<BetSettlementMessage> sent = captor.getAllValues();
        assertThat(sent).hasSize(2);
        assertThat(sent.get(0).betId()).isEqualTo("bet-1");
        assertThat(sent.get(0).won()).isTrue();
        assertThat(sent.get(1).betId()).isEqualTo("bet-2");
        assertThat(sent.get(1).won()).isFalse();
    }

    @Test
    void triggerSettlement_isNoopWhenEventAlreadyProcessed() {
        when(processedRepository.existsById("event-1")).thenReturn(true);

        service.triggerSettlement(new EventOutcomeMessage("event-1", "Final", "winner-A"));

        verify(betRepository, never()).findByEventIdAndStatus(any(), any());
        verify(settlementProducer, never()).publish(any());
    }

    @Test
    void triggerSettlement_isNoopWhenNoOpenBets() {
        when(betRepository.findByEventIdAndStatus("event-99", BetStatus.OPEN))
                .thenReturn(List.of());

        service.triggerSettlement(new EventOutcomeMessage("event-99", "Friendly", "winner-Z"));

        verify(settlementProducer, never()).publish(any());
    }

    @Test
    void settleBet_marksOpenBetAsWonAndStampsSettledAt() {
        Bet bet = bet("bet-1", "event-1", "winner-A");
        when(betRepository.findById("bet-1")).thenReturn(Optional.of(bet));

        service.settleBet(new BetSettlementMessage(
                "bet-1", "user-1", "event-1", "market-1", "winner-A", true, BigDecimal.TEN));

        assertThat(bet.getStatus()).isEqualTo(BetStatus.WON);
        assertThat(bet.getSettledAt()).isNotNull();
        verify(betRepository).save(bet);
    }

    @Test
    void settleBet_marksOpenBetAsLostWhenWinnerDiffers() {
        Bet bet = bet("bet-2", "event-1", "winner-B");
        when(betRepository.findById("bet-2")).thenReturn(Optional.of(bet));

        service.settleBet(new BetSettlementMessage(
                "bet-2", "user-1", "event-1", "market-1", "winner-A", false, BigDecimal.TEN));

        assertThat(bet.getStatus()).isEqualTo(BetStatus.LOST);
        verify(betRepository).save(bet);
    }

    @Test
    void settleBet_isIdempotent_skipsAlreadySettledBet() {
        Bet bet = bet("bet-1", "event-1", "winner-A");
        bet.setStatus(BetStatus.WON);
        when(betRepository.findById("bet-1")).thenReturn(Optional.of(bet));

        service.settleBet(new BetSettlementMessage(
                "bet-1", "user-1", "event-1", "market-1", "winner-A", true, BigDecimal.TEN));

        verify(betRepository, never()).save(any());
    }

    @Test
    void settleBet_isSafeWhenBetMissing() {
        when(betRepository.findById("ghost")).thenReturn(Optional.empty());

        service.settleBet(new BetSettlementMessage(
                "ghost", "user-1", "event-1", "market-1", "winner-A", true, BigDecimal.TEN));

        verify(betRepository, never()).save(any());
    }

    private static Bet bet(String betId, String eventId, String winnerId) {
        Bet b = new Bet(betId, "user-1", eventId, "market-1", winnerId, BigDecimal.TEN);
        b.setStatus(BetStatus.OPEN);
        return b;
    }
}
