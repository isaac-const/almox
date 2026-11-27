package dev.almox.stock.service;

import dev.almox.alerts.service.OutboxService;
import dev.almox.catalog.domain.Product;
import dev.almox.stock.repo.StockBalanceRepository;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Detecta o cruzamento do ponto de reposição. O alerta sai uma vez quando o estoque cai até o ponto
 * e só volta a sair depois que o estoque for reposto acima dele (sem repetir a cada saída).
 */
@Component
public class LowStockMonitor {
    public static final String EVENT_TYPE = "LOW_STOCK";

    private final StockBalanceRepository balances;
    private final OutboxService outbox;

    public LowStockMonitor(StockBalanceRepository balances, OutboxService outbox) {
        this.balances = balances;
        this.outbox = outbox;
    }

    public void evaluate(Product p) {
        BigDecimal available = balances.totalAvailable(p.getId());
        boolean low = p.getReorderPoint().signum() > 0 && available.compareTo(p.getReorderPoint()) <= 0;
        if (low && !p.isLowStockNotified()) {
            p.markLowStockNotified(true);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("sku", p.getSku());
            payload.put("name", p.getName());
            payload.put("available", available);
            payload.put("reorderPoint", p.getReorderPoint());
            payload.put("suggestedOrderQuantity", p.getReorderQuantity());
            outbox.record(EVENT_TYPE, p.getId(), payload);
        } else if (!low && p.isLowStockNotified()) {
            p.markLowStockNotified(false);
        }
    }
}
