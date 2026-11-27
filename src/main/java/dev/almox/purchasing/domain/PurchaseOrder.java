package dev.almox.purchasing.domain;

import dev.almox.common.DomainException;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "purchase_orders")
public class PurchaseOrder {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true, length = 30)
    private String number;
    @Column(nullable = false, length = 160)
    private String supplier;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private PoStatus status = PoStatus.DRAFT;
    @Column(length = 300)
    private String notes;
    @Column(name = "created_by", nullable = false, length = 60)
    private String createdBy;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "sent_at")
    private Instant sentAt;
    @Version
    private long version;
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<PurchaseOrderLine> lines = new ArrayList<>();

    protected PurchaseOrder() {}

    public PurchaseOrder(String number, String supplier, String notes, String createdBy, Instant createdAt) {
        this.number = number;
        this.supplier = supplier.trim();
        this.notes = notes;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public void addLine(Long productId, BigDecimal qty, long unitCostCents) {
        if (status != PoStatus.DRAFT) throw new DomainException.BusinessRule("Só é possível editar pedidos em rascunho");
        if (qty.signum() <= 0) throw new DomainException.BusinessRule("A quantidade pedida deve ser maior que zero");
        if (lines.stream().anyMatch(l -> l.getProductId().equals(productId))) {
            throw new DomainException.BusinessRule("O produto já está neste pedido; ajuste a quantidade da linha existente");
        }
        lines.add(new PurchaseOrderLine(this, productId, qty, unitCostCents));
    }

    public void send(Instant now) {
        if (status != PoStatus.DRAFT) throw new DomainException.BusinessRule("Só pedidos em rascunho podem ser enviados");
        if (lines.isEmpty()) throw new DomainException.BusinessRule("O pedido não tem itens");
        status = PoStatus.SENT;
        sentAt = now;
    }

    public void requireReceivable() {
        if (status != PoStatus.SENT && status != PoStatus.PARTIALLY_RECEIVED) {
            throw new DomainException.BusinessRule("O pedido " + number + " não está aberto para recebimento (situação: " + status.label() + ")");
        }
    }

    public PurchaseOrderLine line(Long lineId) {
        return lines.stream().filter(l -> l.getId().equals(lineId)).findFirst()
                .orElseThrow(() -> new DomainException.NotFound("Linha " + lineId + " do pedido " + number));
    }

    /** Recalcula a situação depois de um recebimento. */
    public void refreshStatus() {
        boolean all = lines.stream().allMatch(l -> l.pending().signum() == 0);
        boolean any = lines.stream().anyMatch(l -> l.getReceivedQty().signum() > 0);
        status = all ? PoStatus.RECEIVED : any ? PoStatus.PARTIALLY_RECEIVED : status;
    }

    public void cancel() {
        boolean received = lines.stream().anyMatch(l -> l.getReceivedQty().signum() > 0);
        if (received || status == PoStatus.RECEIVED || status == PoStatus.CANCELLED) {
            throw new DomainException.BusinessRule("Pedido com recebimento ou já encerrado não pode ser cancelado");
        }
        status = PoStatus.CANCELLED;
    }

    public long totalCents() {
        return lines.stream().mapToLong(l -> l.getOrderedQty().multiply(BigDecimal.valueOf(l.getUnitCostCents()))
                .setScale(0, java.math.RoundingMode.HALF_UP).longValue()).sum();
    }

    public Long getId() { return id; }
    public String getNumber() { return number; }
    public String getSupplier() { return supplier; }
    public PoStatus getStatus() { return status; }
    public String getNotes() { return notes; }
    public String getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getSentAt() { return sentAt; }
    public List<PurchaseOrderLine> getLines() { return lines; }
}
