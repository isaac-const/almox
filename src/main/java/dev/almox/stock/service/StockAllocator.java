package dev.almox.stock.service;

import dev.almox.common.DomainException;
import dev.almox.stock.domain.StockBalance;
import dev.almox.stock.repo.StockBalanceRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Escolhe de quais saldos tirar uma quantidade, na ordem FEFO (vence primeiro, sai primeiro).
 * Usado por saída, transferência e reserva, para que as três regras nunca divirjam.
 * Chame sempre com o produto já travado (veja {@code ProductRepository#findByIdForUpdate}).
 */
@Component
public class StockAllocator {
    public record Slice(StockBalance balance, BigDecimal quantity) {}

    private final StockBalanceRepository balances;

    public StockAllocator(StockBalanceRepository balances) {
        this.balances = balances;
    }

    public List<Slice> allocate(Long productId, Long warehouseId, BigDecimal quantity, LocalDate today) {
        if (quantity == null || quantity.signum() <= 0) {
            throw new DomainException.BusinessRule("A quantidade deve ser maior que zero");
        }
        List<StockBalance> candidates = balances.findFefoCandidates(productId, warehouseId, today);
        List<Slice> slices = new ArrayList<>();
        BigDecimal remaining = quantity;
        BigDecimal totalAvailable = BigDecimal.ZERO;
        for (StockBalance b : candidates) {
            totalAvailable = totalAvailable.add(b.available());
            if (remaining.signum() > 0) {
                BigDecimal take = b.available().min(remaining);
                slices.add(new Slice(b, take));
                remaining = remaining.subtract(take);
            }
        }
        if (remaining.signum() > 0) throw new DomainException.InsufficientStock(quantity, totalAvailable);
        return slices;
    }
}
