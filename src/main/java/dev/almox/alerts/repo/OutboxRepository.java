package dev.almox.alerts.repo;

import dev.almox.alerts.domain.OutboxEvent;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxRepository extends JpaRepository<OutboxEvent, Long> {

    /** SKIP LOCKED: várias instâncias do dispatcher podem rodar juntas sem publicar o mesmo evento duas vezes. */
    @Query(value = """
            select * from outbox_events
            where published_at is null and attempts < :maxAttempts
            order by id limit :batch for update skip locked
            """, nativeQuery = true)
    List<OutboxEvent> lockPending(@Param("batch") int batch, @Param("maxAttempts") int maxAttempts);

    long countByPublishedAtIsNull();
}
