package com.sporty.betting.config;

import com.sporty.betting.domain.Bet;
import com.sporty.betting.repository.BetRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final BetRepository betRepository;

    public DataSeeder(BetRepository betRepository) {
        this.betRepository = betRepository;
    }

    @Override
    public void run(String... args) {
        if (betRepository.count() > 0) {
            return;
        }
        List<Bet> seeds = List.of(
                new Bet("bet-1", "user-100", "event-1", "market-1", "winner-A", new BigDecimal("25.00")),
                new Bet("bet-2", "user-101", "event-1", "market-1", "winner-B", new BigDecimal("50.00")),
                new Bet("bet-3", "user-102", "event-1", "market-2", "winner-A", new BigDecimal("10.00")),
                new Bet("bet-4", "user-103", "event-2", "market-1", "winner-X", new BigDecimal("75.00")),
                new Bet("bet-5", "user-104", "event-2", "market-1", "winner-Y", new BigDecimal("120.00"))
        );
        betRepository.saveAll(seeds);
        log.info("Seeded {} sample bet(s)", seeds.size());
    }
}
