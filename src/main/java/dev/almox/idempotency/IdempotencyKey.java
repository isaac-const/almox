package dev.almox.idempotency;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "idempotency_keys")
public class IdempotencyKey {
    @Id
    @Column(name = "key", length = 80)
    private String key;
    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;
    @Column(name = "response_json", nullable = false, columnDefinition = "text")
    private String responseJson;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected IdempotencyKey() {}

    public IdempotencyKey(String key, String requestHash, String responseJson, Instant createdAt) {
        this.key = key;
        this.requestHash = requestHash;
        this.responseJson = responseJson;
        this.createdAt = createdAt;
    }

    public String getKey() { return key; }
    public String getRequestHash() { return requestHash; }
    public String getResponseJson() { return responseJson; }
}
