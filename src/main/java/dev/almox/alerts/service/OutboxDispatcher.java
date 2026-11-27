package dev.almox.alerts.service;

import dev.almox.alerts.domain.OutboxEvent;
import dev.almox.alerts.repo.OutboxRepository;
import java.time.Clock;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Publica os eventos pendentes do outbox. Entrega "pelo menos uma vez": se publicar falhar, tenta de novo depois. */
@Component
public class OutboxDispatcher {
    private static final Logger log = LoggerFactory.getLogger(OutboxDispatcher.class);
    static final int BATCH = 50;
    static final int MAX_ATTEMPTS = 10;

    private final OutboxRepository repo;
    private final AlertPublisher publisher;
    private final Clock clock;

    public OutboxDispatcher(OutboxRepository repo, AlertPublisher publisher, Clock clock) {
        this.repo = repo;
        this.publisher = publisher;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${almox.outbox.poll-ms:5000}")
    public void tick() {
        dispatchBatch();
    }

    /** Devolve quantos eventos foram publicados nesta rodada. */
    @Transactional
    public int dispatchBatch() {
        List<OutboxEvent> pending = repo.lockPending(BATCH, MAX_ATTEMPTS);
        int published = 0;
        for (OutboxEvent e : pending) {
            try {
                publisher.publish(e);
                e.markPublished(clock.instant());
                published++;
            } catch (RuntimeException ex) {
                e.markFailed();
                log.warn("falha ao publicar evento {} (tentativa {}): {}", e.getId(), e.getAttempts(), ex.getMessage());
            }
        }
        return published;
    }
}
