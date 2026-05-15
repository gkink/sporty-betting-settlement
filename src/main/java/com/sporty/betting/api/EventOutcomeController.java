package com.sporty.betting.api;

import com.sporty.betting.api.dto.EventOutcomeRequest;
import com.sporty.betting.messaging.EventOutcomeMessage;
import com.sporty.betting.service.EventOutcomeService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/event-outcomes")
public class EventOutcomeController {

    private final EventOutcomeService eventOutcomeService;

    public EventOutcomeController(EventOutcomeService eventOutcomeService) {
        this.eventOutcomeService = eventOutcomeService;
    }

    @PostMapping
    public ResponseEntity<Void> publish(@Valid @RequestBody EventOutcomeRequest request) {
        eventOutcomeService.publishEventOutcome(
                new EventOutcomeMessage(
                        request.eventId(),
                        request.eventName(),
                        request.eventWinnerId()
                )
        );
        return ResponseEntity.accepted().build();
    }
}
