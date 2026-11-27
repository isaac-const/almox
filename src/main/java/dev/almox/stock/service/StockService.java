package dev.almox.stock.service;

import dev.almox.catalog.domain.Product;
import dev.almox.catalog.repo.ProductRepository;
import dev.almox.common.DomainException;
import dev.almox.stock.domain.Lot;
import dev.almox.stock.domain.MovementType;
import dev.almox.stock.domain.StockBalance;
import dev.almox.stock.domain.StockMovement;
import dev.almox.stock.repo.LotRepository;
import dev.almox.stock.repo.StockBalanceRepository;
import dev.almox.stock.repo.StockMovementRepository;
import dev.almox.warehouse.service.WarehouseService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Operações que mudam estoque. Toda operação:
 * 1) trava a linha do produto (serializa operações do mesmo produto, sem deadlock);
 * 2) valida as regras de negócio;
 * 3) altera o saldo e grava o movimento no livro, na mesma transação;
 * 4) reavalia o ponto de reposição.
 */
@Service
public class StockService {
    public record Receipt(Long productId, Long warehouseId, BigDecimal quantity, String lotCode, LocalDate expiresOn,
                          String reason, String reference, String user) {}

    public record Issue(Long productId, Long warehouseId, BigDecimal quantity, String reason, String reference, String user) {}

    public record Transfer(Long productId, Long fromWarehouseId, Long toWarehouseId, BigDecimal quantity,
                           String reason, String user) {}

    /** Contagem física: "o saldo real deste item é X". */
    public record Count(Long productId, Long warehouseId, Long lotId, BigDecimal countedQuantity, String reason, String user) {}

    private final ProductRepository products;
    private final WarehouseService warehouses;
    private final LotRepository lots;
    private final StockBalanceRepository balances;
    private final StockMovementRepository movements;
    private final StockAllocator allocator;
    private final LowStockMonitor lowStock;
    private final Clock clock;

    public StockService(ProductRepository products, WarehouseService warehouses, LotRepository lots,
                        StockBalanceRepository balances, StockMovementRepository movements, StockAllocator allocator,
                        LowStockMonitor lowStock, Clock clock) {
        this.products = products;
        this.warehouses = warehouses;
        this.lots = lots;
        this.balances = balances;
        this.movements = movements;
        this.allocator = allocator;
        this.lowStock = lowStock;
        this.clock = clock;
    }

    @Transactional
    public List<StockMovement> receive(Receipt c) {
        Product p = lockActive(c.productId());
        warehouses.requireActive(c.warehouseId());
        requirePositive(c.quantity());
        Lot lot = resolveLotForReceipt(p, c);
        StockBalance b = balanceFor(p.getId(), c.warehouseId(), lot == null ? null : lot.getId());
        b.receive(c.quantity());
        StockMovement m = record(MovementType.RECEIPT, b, c.quantity(), c.reason(), c.reference(), null, c.user());
        lowStock.evaluate(p);
        return List.of(m);
    }

    @Transactional
    public List<StockMovement> issue(Issue c) {
        Product p = lockActive(c.productId());
        warehouses.requireActive(c.warehouseId());
        List<StockMovement> out = new ArrayList<>();
        for (StockAllocator.Slice s : allocator.allocate(p.getId(), c.warehouseId(), c.quantity(), today())) {
            s.balance().issue(s.quantity());
            out.add(record(MovementType.ISSUE, s.balance(), s.quantity(), c.reason(), c.reference(), null, c.user()));
        }
        lowStock.evaluate(p);
        return out;
    }

    @Transactional
    public List<StockMovement> transfer(Transfer c) {
        if (c.fromWarehouseId().equals(c.toWarehouseId())) {
            throw new DomainException.BusinessRule("Origem e destino da transferência devem ser depósitos diferentes");
        }
        Product p = lockActive(c.productId());
        warehouses.requireActive(c.fromWarehouseId());
        warehouses.requireActive(c.toWarehouseId());
        UUID group = UUID.randomUUID();
        List<StockMovement> out = new ArrayList<>();
        for (StockAllocator.Slice s : allocator.allocate(p.getId(), c.fromWarehouseId(), c.quantity(), today())) {
            s.balance().issue(s.quantity());
            out.add(record(MovementType.TRANSFER_OUT, s.balance(), s.quantity(), c.reason(), null, group, c.user()));
            StockBalance dest = balanceFor(p.getId(), c.toWarehouseId(), s.balance().getLotId());
            dest.receive(s.quantity());
            out.add(record(MovementType.TRANSFER_IN, dest, s.quantity(), c.reason(), null, group, c.user()));
        }
        lowStock.evaluate(p);
        return out;
    }

    /** Ajuste por contagem. Sem diferença, não grava nada. O motivo é obrigatório (é trilha de auditoria). */
    @Transactional
    public List<StockMovement> adjust(Count c) {
        if (c.reason() == null || c.reason().trim().length() < 3) {
            throw new DomainException.BusinessRule("Informe o motivo do ajuste (ex.: contagem de inventário, avaria)");
        }
        Product p = lockActive(c.productId());
        warehouses.requireActive(c.warehouseId());
        if (p.isTracksLots() && c.lotId() == null) {
            throw new DomainException.BusinessRule("Este produto controla lote: informe o lote contado");
        }
        StockBalance b = balanceFor(p.getId(), c.warehouseId(), c.lotId());
        BigDecimal delta = b.adjustTo(c.countedQuantity());
        if (delta.signum() == 0) return List.of();
        MovementType type = delta.signum() > 0 ? MovementType.ADJUSTMENT_IN : MovementType.ADJUSTMENT_OUT;
        StockMovement m = record(type, b, delta.abs(), c.reason().trim(), null, null, c.user());
        lowStock.evaluate(p);
        return List.of(m);
    }

    /** Cumprimento de reserva: baixa o saldo que estava reservado e grava a saída. Chamado só dentro de transação. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public StockMovement fulfillReserved(StockBalance b, BigDecimal qty, String reference, String user) {
        b.consumeReserved(qty);
        return record(MovementType.ISSUE, b, qty, "Cumprimento de reserva", reference, null, user);
    }

    /** Reavalia o ponto de reposição de um produto (usado quando só a reserva mudou). */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void reevaluate(Product p) {
        lowStock.evaluate(p);
    }

    // ---- auxiliares ----------------------------------------------------------------

    private Product lockActive(Long productId) {
        Product p = products.findByIdForUpdate(productId).orElseThrow(() -> new DomainException.NotFound("Produto"));
        if (!p.isActive()) throw new DomainException.BusinessRule("O produto " + p.getSku() + " está inativo");
        return p;
    }

    private Lot resolveLotForReceipt(Product p, Receipt c) {
        boolean hasCode = c.lotCode() != null && !c.lotCode().isBlank();
        if (!p.isTracksLots()) {
            if (hasCode) throw new DomainException.BusinessRule("O produto " + p.getSku() + " não controla lote");
            return null;
        }
        if (!hasCode) throw new DomainException.BusinessRule("O produto " + p.getSku() + " controla lote: informe o código do lote");
        if (c.expiresOn() != null && c.expiresOn().isBefore(today())) {
            throw new DomainException.BusinessRule("Não é possível receber um lote já vencido (" + c.expiresOn() + ")");
        }
        String code = c.lotCode().trim();
        return lots.findByProductIdAndCode(p.getId(), code).map(existing -> {
            if (c.expiresOn() != null && !c.expiresOn().equals(existing.getExpiresOn())) {
                throw new DomainException.BusinessRule("O lote " + code + " já existe com validade "
                        + existing.getExpiresOn());
            }
            return existing;
        }).orElseGet(() -> lots.save(new Lot(p.getId(), code, c.expiresOn(), clock.instant())));
    }

    private StockBalance balanceFor(Long productId, Long warehouseId, Long lotId) {
        return balances.findByKey(productId, warehouseId, lotId)
                .orElseGet(() -> balances.save(new StockBalance(productId, warehouseId, lotId)));
    }

    private StockMovement record(MovementType type, StockBalance b, BigDecimal qty, String reason, String reference,
                                 UUID group, String user) {
        return movements.save(new StockMovement(type, b.getProductId(), b.getWarehouseId(), b.getLotId(), qty,
                reason, reference, group, user, clock.instant()));
    }

    private static void requirePositive(BigDecimal q) {
        if (q == null || q.signum() <= 0) throw new DomainException.BusinessRule("A quantidade deve ser maior que zero");
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }
}
