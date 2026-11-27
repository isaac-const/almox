package dev.almox.stock.domain;

import dev.almox.common.DomainException;
import jakarta.persistence.*;
import java.math.BigDecimal;

/**
 * Saldo de um produto em um depósito (e lote, quando o produto controla lote).
 * As regras de saldo vivem aqui: nenhum código de fora consegue deixá-lo negativo ou reservar além do que existe.
 */
@Entity
@Table(name = "stock_balances")
public class StockBalance {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "product_id", nullable = false)
    private Long productId;
    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;
    @Column(name = "lot_id")
    private Long lotId;
    @Column(name = "on_hand", nullable = false, precision = 18, scale = 3)
    private BigDecimal onHand = BigDecimal.ZERO;
    @Column(nullable = false, precision = 18, scale = 3)
    private BigDecimal reserved = BigDecimal.ZERO;
    @Version
    private long version;

    protected StockBalance() {}

    public StockBalance(Long productId, Long warehouseId, Long lotId) {
        this.productId = productId;
        this.warehouseId = warehouseId;
        this.lotId = lotId;
    }

    public BigDecimal available() { return onHand.subtract(reserved); }

    public void receive(BigDecimal qty) {
        requirePositive(qty);
        onHand = onHand.add(qty);
    }

    /** Baixa saldo livre (não reservado). */
    public void issue(BigDecimal qty) {
        requirePositive(qty);
        if (available().compareTo(qty) < 0) throw new DomainException.InsufficientStock(qty, available());
        onHand = onHand.subtract(qty);
    }

    public void reserve(BigDecimal qty) {
        requirePositive(qty);
        if (available().compareTo(qty) < 0) throw new DomainException.InsufficientStock(qty, available());
        reserved = reserved.add(qty);
    }

    public void release(BigDecimal qty) {
        requirePositive(qty);
        if (reserved.compareTo(qty) < 0) throw new DomainException.BusinessRule("Liberação maior que o reservado");
        reserved = reserved.subtract(qty);
    }

    /** Baixa saldo que estava reservado (cumprimento da reserva). */
    public void consumeReserved(BigDecimal qty) {
        release(qty);
        onHand = onHand.subtract(qty);
    }

    /** Ajuste de inventário: leva o saldo ao valor contado, sem passar do que já está reservado. */
    public BigDecimal adjustTo(BigDecimal counted) {
        if (counted.signum() < 0) throw new DomainException.BusinessRule("A quantidade contada não pode ser negativa");
        if (counted.compareTo(reserved) < 0) {
            throw new DomainException.BusinessRule("Não é possível ajustar para " + counted.stripTrailingZeros().toPlainString()
                    + ": há " + reserved.stripTrailingZeros().toPlainString() + " reservado");
        }
        BigDecimal delta = counted.subtract(onHand);
        onHand = counted;
        return delta;
    }

    private static void requirePositive(BigDecimal qty) {
        if (qty == null || qty.signum() <= 0) throw new DomainException.BusinessRule("A quantidade deve ser maior que zero");
    }

    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public Long getWarehouseId() { return warehouseId; }
    public Long getLotId() { return lotId; }
    public BigDecimal getOnHand() { return onHand; }
    public BigDecimal getReserved() { return reserved; }
}
