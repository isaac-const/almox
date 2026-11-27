package dev.almox.web;

import dev.almox.catalog.service.ProductService;
import dev.almox.common.DomainException;
import dev.almox.stock.domain.MovementType;
import dev.almox.stock.service.MovementQueryService;
import dev.almox.stock.service.StockQueryService;
import dev.almox.stock.service.StockQueryService.ProductStock;
import dev.almox.warehouse.service.WarehouseService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class DashboardUi {
    public record Bar(String label, int inPct, int outPct, BigDecimal in, BigDecimal out, long movements) {}

    private final StockQueryService query;
    private final WarehouseService warehouses;
    private final ProductService products;
    private final MovementQueryService movements;
    private final Clock clock;

    public DashboardUi(StockQueryService query, WarehouseService warehouses, ProductService products,
                       MovementQueryService movements, Clock clock) {
        this.query = query;
        this.warehouses = warehouses;
        this.products = products;
        this.movements = movements;
        this.clock = clock;
    }

    @GetMapping("/")
    String dashboard(Model m) {
        var flow = query.flowPerDay(14);
        BigDecimal max = flow.stream().map(f -> f.in().max(f.out())).max(BigDecimal::compareTo).orElse(BigDecimal.ONE);
        if (max.signum() == 0) max = BigDecimal.ONE;
        final BigDecimal top = max;
        List<Bar> bars = flow.stream().map(f -> new Bar(f.day().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM")),
                pct(f.in(), top), pct(f.out(), top), f.in(), f.out(), f.movements())).toList();
        var valuation = query.valuation();
        long maxCat = valuation.byCategory().stream().mapToLong(StockQueryService.CategoryValue::valueCents).max().orElse(1);
        m.addAttribute("page", "dashboard");
        m.addAttribute("kpis", query.kpis());
        m.addAttribute("bars", bars);
        m.addAttribute("low", query.lowStock().stream().limit(6).toList());
        m.addAttribute("expiring", query.expiring(StockQueryService.EXPIRING_DAYS).stream().limit(6).toList());
        m.addAttribute("valuation", valuation);
        m.addAttribute("maxCat", Math.max(maxCat, 1));
        return "dashboard";
    }

    private static int pct(BigDecimal v, BigDecimal max) {
        return v.signum() == 0 ? 0 : Math.max(3, v.multiply(BigDecimal.valueOf(100)).divide(max, 0, java.math.RoundingMode.HALF_UP).intValue());
    }

    @GetMapping("/estoque")
    String stock(@RequestParam(required = false) String q, @RequestParam(required = false) Long warehouse,
                 @RequestParam(required = false) String category, @RequestParam(defaultValue = "todos") String status,
                 @RequestParam(required = false) String fragment, Model m) {
        LocalDate today = LocalDate.now(clock);
        List<ProductStock> rows = query.overview(q, warehouse, category).stream().filter(p -> switch (status) {
            case "baixo" -> p.status() == StockQueryService.Status.LOW;
            case "zerado" -> p.status() == StockQueryService.Status.OUT;
            case "vencendo" -> p.expiringSoon(today);
            default -> true;
        }).toList();
        m.addAttribute("page", "stock");
        m.addAttribute("rows", rows);
        m.addAttribute("q", q == null ? "" : q);
        m.addAttribute("warehouse", warehouse);
        m.addAttribute("category", category == null ? "" : category);
        m.addAttribute("status", status);
        m.addAttribute("warehouses", warehouses.listActive());
        m.addAttribute("categories", products.categories());
        m.addAttribute("totalValue", rows.stream().mapToLong(ProductStock::valueCents).sum());
        return fragment != null ? "estoque :: tabela" : "estoque";
    }

    @GetMapping("/estoque/{id}")
    String product(@PathVariable Long id, Model m) {
        var p = products.get(id);
        m.addAttribute("page", "stock");
        m.addAttribute("p", p);
        m.addAttribute("lots", query.lotsOf(id));
        m.addAttribute("recent", query.ledger(id, null, 12));
        m.addAttribute("warehouses", warehouses.listActive());
        m.addAttribute("types", MovementType.values());
        var overview = query.overview(p.getSku(), null, "").stream().filter(r -> r.productId() == id).findFirst()
                .orElseThrow(() -> new DomainException.NotFound("Produto"));
        m.addAttribute("s", overview);
        return "produto";
    }
}
