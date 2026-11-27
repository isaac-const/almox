package dev.almox.stock.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Linha do livro de movimentações. Só é criada, nunca alterada. */
@Entity
@Table(name = "stock_movements")
public class StockMovement {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "product_id", nullable = false, updatable = false)
    private Long productId;
    @Column(name = "warehouse_id", nullable = false, updatable = false)
    private Long warehouseId;
    @Column(name = "lot_id", updatable = false)
    private Long lotId;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20, updatable = false)
    private MovementType type;
    @Column(nullable = false, precision = 18, scale = 3, updatable = false)
    private BigDecimal quantity;
    @Column(length = 200, updatable = false)
    private String reason;
    @Column(length = 80, updatable = false)
    private String reference;
    @Column(name = "transfer_group", updatable = false)
    private UUID transferGroup;
    @Column(name = "created_by", nullable = false, length = 60, updatable = false)
    private String createdBy;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected StockMovement() {}

    public StockMovement(MovementType type, Long productId, Long warehouseId, Long lotId, BigDecimal quantity,
                         String reason, String reference, UUID transferGroup, String createdBy, Instant createdAt) {
        this.type = type;
        this.productId = productId;
        this.warehouseId = warehouseId;
        this.lotId = lotId;
        this.quantity = quantity;
        this.reason = reason;
        this.reference = reference;
        this.transferGroup = transferGroup;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public BigDecimal signedQuantity() { return quantity.multiply(BigDecimal.valueOf(type.sign())); }

    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public Long getWarehouseId() { return warehouseId; }
    public Long getLotId() { return lotId; }
    public MovementType getType() { return type; }
    public BigDecimal getQuantity() { return quantity; }
    public String getReason() { return reason; }
    public String getReference() { return reference; }
    public UUID getTransferGroup() { return transferGroup; }
    public String getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
}
