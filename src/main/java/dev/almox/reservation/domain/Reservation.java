package dev.almox.reservation.domain;

import dev.almox.common.DomainException;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Separa estoque para um pedido sem tirá-lo do depósito. Se não for cumprida até {@code expiresAt}, é liberada. */
@Entity
@Table(name = "reservations")
public class Reservation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "order_ref", nullable = false, length = 80)
    private String orderRef;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;
    @Column(nullable = false, precision = 18, scale = 3)
    private BigDecimal quantity;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 12)
    private ReservationStatus status = ReservationStatus.ACTIVE;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "created_by", nullable = false, length = 60)
    private String createdBy;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @OneToMany(mappedBy = "reservation", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ReservationAllocation> allocations = new ArrayList<>();

    protected Reservation() {}

    public Reservation(String orderRef, Long productId, Long warehouseId, BigDecimal quantity, Instant expiresAt,
                       String createdBy, Instant createdAt) {
        this.orderRef = orderRef.trim();
        this.productId = productId;
        this.warehouseId = warehouseId;
        this.quantity = quantity;
        this.expiresAt = expiresAt;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public void allocate(Long balanceId, BigDecimal qty) { allocations.add(new ReservationAllocation(this, balanceId, qty)); }

    public void requireActive() {
        if (status != ReservationStatus.ACTIVE) {
            throw new DomainException.Conflict("A reserva " + id + " não está ativa (situação: " + status + ")");
        }
    }

    public void markFulfilled() { requireActive(); status = ReservationStatus.FULFILLED; }
    public void markCancelled() { requireActive(); status = ReservationStatus.CANCELLED; }
    public void markExpired() { requireActive(); status = ReservationStatus.EXPIRED; }

    public Long getId() { return id; }
    public String getOrderRef() { return orderRef; }
    public Long getProductId() { return productId; }
    public Long getWarehouseId() { return warehouseId; }
    public BigDecimal getQuantity() { return quantity; }
    public ReservationStatus getStatus() { return status; }
    public Instant getExpiresAt() { return expiresAt; }
    public String getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public List<ReservationAllocation> getAllocations() { return allocations; }
}
