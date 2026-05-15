package com.sporty.betting.repository;

import com.sporty.betting.domain.ProcessedEventOutcome;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedEventOutcomeRepository
        extends JpaRepository<ProcessedEventOutcome, String> {
}
