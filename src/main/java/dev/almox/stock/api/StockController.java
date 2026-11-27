package dev.almox.stock.api;

import dev.almox.stock.service.ReconciliationService;
import dev.almox.stock.service.StockQueryService;
import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class StockController {
    private final StockQueryService query;
    private final ReconciliationService reconciliation;

    public StockController(StockQueryService query, ReconciliationService reconciliation) {
        this.query = query;
        this.reconciliation = reconciliation;
    }

    @GetMapping("/stock")
    @Operation(summary = "Posição de estoque por produto", description = "Soma dos depósitos, ou de um depósito se informado.")
    public List<StockQueryService.ProductStock> stock(@RequestParam(required = false) String q,
                                                      @RequestParam(required = false) Long warehouseId,
                                                      @RequestParam(required = false) String category) {
        return query.overview(q, warehouseId, category);
    }

    @GetMapping("/stock/products/{productId}/lots")
    @Operation(summary = "Saldos de um produto por depósito e lote")
    public List<StockQueryService.LotStock> lots(@PathVariable long productId) {
        return query.lotsOf(productId);
    }

    @GetMapping("/stock/reconciliation")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Conferência saldo × livro", description = "Lista divergências entre o saldo materializado e a soma das movimentações. Vazio = tudo certo.")
    public List<ReconciliationService.Divergence> reconcile() {
        return reconciliation.check();
    }

    @GetMapping("/reports/valuation")
    @Operation(summary = "Valor do estoque (custo) por categoria")
    public StockQueryService.Valuation valuation() {
        return query.valuation();
    }

    @GetMapping("/reports/low-stock")
    @Operation(summary = "Produtos no ponto de reposição ou abaixo, com a quantidade sugerida de compra")
    public List<StockQueryService.LowStockItem> lowStock() {
        return query.lowStock();
    }

    @GetMapping("/reports/expiring")
    @Operation(summary = "Lotes vencidos ou que vencem nos próximos N dias")
    public List<StockQueryService.ExpiringLot> expiring(@RequestParam(defaultValue = "30") int days) {
        return query.expiring(Math.min(Math.max(days, 0), 365));
    }
}
