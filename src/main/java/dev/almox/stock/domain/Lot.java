package dev.almox.stock.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "lots")
public class Lot {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(nullable = false, length = 60)
    private String code;
    @Column(name = "expires_on")
    private LocalDate expiresOn;
    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    protected Lot() {}

    public Lot(Long productId, String code, LocalDate expiresOn, Instant receivedAt) {
        this.productId = productId;
        this.code = code.trim();
        this.expiresOn = expiresOn;
        this.receivedAt = receivedAt;
    }

    public boolean isExpiredOn(LocalDate day) { return expiresOn != null && expiresOn.isBefore(day); }

    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public String getCode() { return code; }
    public LocalDate getExpiresOn() { return expiresOn; }
    public Instant getReceivedAt() { return receivedAt; }
}
