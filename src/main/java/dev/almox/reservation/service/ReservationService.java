package dev.almox.reservation.service;

import dev.almox.catalog.domain.Product;
import dev.almox.catalog.repo.ProductRepository;
import dev.almox.common.DomainException;
import dev.almox.reservation.domain.Reservation;
import dev.almox.reservation.domain.ReservationAllocation;
import dev.almox.reservation.domain.ReservationStatus;
import dev.almox.reservation.repo.ReservationRepository;
import dev.almox.stock.domain.StockBalance;
import dev.almox.stock.repo.StockBalanceRepository;
import dev.almox.stock.service.StockAllocator;
import dev.almox.stock.service.StockService;
import dev.almox.warehouse.service.WarehouseService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReservationService {
    public static final Duration MAX_TTL = Duration.ofDays(7);

    private final ReservationRepository reservations;
    private final ProductRepository products;
    private final WarehouseService warehouses;
    private final StockAllocator allocator;
    private final StockBalanceRepository balances;
    private final StockService stock;
    private final Clock clock;

    public ReservationService(ReservationRepository reservations, ProductRepository products, WarehouseService warehouses,
                              StockAllocator allocator, StockBalanceRepository balances, StockService stock, Clock clock) {
        this.reservations = reservations;
        this.products = products;
        this.warehouses = warehouses;
        this.allocator = allocator;
        this.balances = balances;
        this.stock = stock;
        this.clock = clock;
    }

    @Transactional
    public Reservation reserve(String orderRef, Long productId, Long warehouseId, BigDecimal quantity, Duration ttl, String user) {
        if (orderRef == null || orderRef.isBlank()) throw new DomainException.BusinessRule("Informe a referência do pedido");
        if (ttl.isNegative() || ttl.isZero() || ttl.compareTo(MAX_TTL) > 0) {
            throw new DomainException.BusinessRule("A validade da reserva deve ficar entre 1 minuto e 7 dias");
        }
        Product p = lockActive(productId);
        warehouses.requireActive(warehouseId);
        if (reservations.existsByOrderRefAndProductIdAndWarehouseIdAndStatus(orderRef.trim(), productId, warehouseId, ReservationStatus.ACTIVE)) {
            throw new DomainException.Conflict("Já existe uma reserva ativa do pedido " + orderRef.trim() + " para este produto neste depósito");
        }
        Reservation r = new Reservation(orderRef, productId, warehouseId, quantity, clock.instant().plus(ttl), user, clock.instant());
        for (StockAllocator.Slice s : allocator.allocate(productId, warehouseId, quantity, LocalDate.now(clock))) {
            s.balance().reserve(s.quantity());
            r.allocate(s.balance().getId(), s.quantity());
        }
        reservations.save(r);
        stock.reevaluate(p);
        return r;
    }

    /** Cumpre a reserva: o que estava separado sai do depósito (um movimento de saída por lote). */
    @Transactional
    public Reservation fulfill(Long id, String user) {
        Reservation r = lockedReservation(id);
        r.markFulfilled();
        for (ReservationAllocation a : r.getAllocations()) {
            StockBalance b = balances.findById(a.getBalanceId()).orElseThrow();
            stock.fulfillReserved(b, a.getQuantity(), r.getOrderRef(), user);
        }
        stock.reevaluate(products.findById(r.getProductId()).orElseThrow());
        return r;
    }

    @Transactional
    public Reservation cancel(Long id) {
        Reservation r = lockedReservation(id);
        r.markCancelled();
        release(r);
        return r;
    }

    /** Expira uma reserva vencida. Idempotente: se já foi cumprida ou cancelada, ignora. */
    @Transactional
    public boolean expire(Long id) {
        Reservation r = lockedReservation(id);
        if (r.getStatus() != ReservationStatus.ACTIVE || !r.getExpiresAt().isBefore(clock.instant())) return false;
        r.markExpired();
        release(r);
        return true;
    }

    @Transactional(readOnly = true)
    public List<Long> dueIds() {
        return reservations.findDueIds(clock.instant());
    }

    @Transactional(readOnly = true)
    public Reservation get(Long id) {
        return reservations.findById(id).orElseThrow(() -> new DomainException.NotFound("Reserva"));
    }

    @Transactional(readOnly = true)
    public List<Reservation> recent(ReservationStatus status) {
        return status == null ? reservations.findTop100ByOrderByIdDesc() : reservations.findTop100ByStatusOrderByIdDesc(status);
    }

    private void release(Reservation r) {
        for (ReservationAllocation a : r.getAllocations()) {
            balances.findById(a.getBalanceId()).orElseThrow().release(a.getQuantity());
        }
        stock.reevaluate(products.findById(r.getProductId()).orElseThrow());
    }

    /** Trava o produto antes de reler a reserva, para decidir com o estado mais recente. */
    private Reservation lockedReservation(Long id) {
        Long productId = reservations.findProductId(id).orElseThrow(() -> new DomainException.NotFound("Reserva"));
        products.findByIdForUpdate(productId).orElseThrow(() -> new DomainException.NotFound("Produto"));
        return reservations.findById(id).orElseThrow(() -> new DomainException.NotFound("Reserva"));
    }

    private Product lockActive(Long productId) {
        Product p = products.findByIdForUpdate(productId).orElseThrow(() -> new DomainException.NotFound("Produto"));
        if (!p.isActive()) throw new DomainException.BusinessRule("O produto " + p.getSku() + " está inativo");
        return p;
    }
}
