package dev.almox.purchasing.domain;

import dev.almox.common.DomainException;
import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "purchase_order_lines")
public class PurchaseOrderLine {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "purchase_order_id")
    private PurchaseOrder order;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "ordered_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal orderedQty;
    @Column(name = "received_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal receivedQty = BigDecimal.ZERO;
    @Column(name = "unit_cost_cents", nullable = false)
    private long unitCostCents;

    protected PurchaseOrderLine() {}

    PurchaseOrderLine(PurchaseOrder order, Long productId, BigDecimal orderedQty, long unitCostCents) {
        this.order = order;
        this.productId = productId;
        this.orderedQty = orderedQty;
        this.unitCostCents = unitCostCents;
    }

    public BigDecimal pending() { return orderedQty.subtract(receivedQty); }

    public void receive(BigDecimal qty) {
        if (qty.signum() <= 0) throw new DomainException.BusinessRule("A quantidade recebida deve ser maior que zero");
        if (qty.compareTo(pending()) > 0) {
            throw new DomainException.BusinessRule("Recebimento de " + qty.stripTrailingZeros().toPlainString()
                    + " excede o pendente (" + pending().stripTrailingZeros().toPlainString() + ")");
        }
        receivedQty = receivedQty.add(qty);
    }

    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public BigDecimal getOrderedQty() { return orderedQty; }
    public BigDecimal getReceivedQty() { return receivedQty; }
    public long getUnitCostCents() { return unitCostCents; }
}
