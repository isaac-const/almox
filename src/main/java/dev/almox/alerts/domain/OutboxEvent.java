package dev.almox.alerts.domain;

import jakarta.persistence.*;
import java.time.Instant;

/** Evento gravado na mesma transação da mudança que o originou; publicado depois por {@code OutboxDispatcher}. */
@Entity
@Table(name = "outbox_events")
public class OutboxEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 40)
    private String type;
    @Column(name = "aggregate_id", nullable = false)
    private Long aggregateId;
    @Column(nullable = false, columnDefinition = "text")
    private String payload;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "published_at")
    private Instant publishedAt;
    @Column(nullable = false)
    private int attempts;

    protected OutboxEvent() {}

    public OutboxEvent(String type, Long aggregateId, String payload, Instant createdAt) {
        this.type = type;
        this.aggregateId = aggregateId;
        this.payload = payload;
        this.createdAt = createdAt;
    }

    public void markPublished(Instant at) { this.publishedAt = at; }
    public void markFailed() { this.attempts++; }

    public Long getId() { return id; }
    public String getType() { return type; }
    public Long getAggregateId() { return aggregateId; }
    public String getPayload() { return payload; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getPublishedAt() { return publishedAt; }
    public int getAttempts() { return attempts; }
}
