package dev.almox.alerts.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.almox.alerts.domain.OutboxEvent;
import dev.almox.alerts.repo.OutboxRepository;
import java.time.Clock;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OutboxService {
    private final OutboxRepository repo;
    private final ObjectMapper json;
    private final Clock clock;

    public OutboxService(OutboxRepository repo, ObjectMapper json, Clock clock) {
        this.repo = repo;
        this.json = json;
        this.clock = clock;
    }

    /** Exige transação aberta: o evento só existe se a mudança que o gerou for confirmada. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String type, Long aggregateId, Map<String, Object> payload) {
        try {
            repo.save(new OutboxEvent(type, aggregateId, json.writeValueAsString(payload), clock.instant()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("payload inválido", e);
        }
    }
}
