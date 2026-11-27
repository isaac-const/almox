package dev.almox.reservation.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;

/** De qual saldo (lote) saiu cada parte da reserva, para cumprir ou liberar exatamente o que foi separado. */
@Entity
@Table(name = "reservation_allocations")
public class ReservationAllocation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "reservation_id")
    private Reservation reservation;
    @Column(name = "balance_id", nullable = false)
    private Long balanceId;
    @Column(nullable = false, precision = 18, scale = 3)
    private BigDecimal quantity;

    protected ReservationAllocation() {}

    ReservationAllocation(Reservation reservation, Long balanceId, BigDecimal quantity) {
        this.reservation = reservation;
        this.balanceId = balanceId;
        this.quantity = quantity;
    }

    public Long getBalanceId() { return balanceId; }
    public BigDecimal getQuantity() { return quantity; }
}
