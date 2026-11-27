package dev.almox.stock.service;

import dev.almox.catalog.domain.Product;
import dev.almox.catalog.service.ProductDeactivationGuard;
import dev.almox.common.DomainException;
import dev.almox.stock.repo.StockBalanceRepository;
import org.springframework.stereotype.Component;

/** Não deixa desativar produto que ainda tem saldo físico. */
@Component
public class StockProductGuard implements ProductDeactivationGuard {
    private final StockBalanceRepository balances;

    public StockProductGuard(StockBalanceRepository balances) {
        this.balances = balances;
    }

    @Override
    public void check(Product product) {
        if (balances.totalOnHand(product.getId()).signum() > 0) {
            throw new DomainException.BusinessRule("O produto " + product.getSku()
                    + " ainda tem saldo em estoque. Dê baixa ou transfira antes de desativar.");
        }
    }
}
