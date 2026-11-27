package dev.almox.web;

import dev.almox.catalog.domain.Product;
import dev.almox.catalog.domain.Unit;
import dev.almox.catalog.service.ProductService;
import dev.almox.purchasing.domain.PoStatus;
import dev.almox.purchasing.domain.PurchaseOrder;
import dev.almox.purchasing.service.PurchaseOrderService;
import dev.almox.stock.service.StockQueryService;
import dev.almox.warehouse.service.WarehouseService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class PurchasingUi {
    private final PurchaseOrderService orders;
    private final ProductService products;
    private final StockQueryService query;
    private final WarehouseService warehouses;

    public PurchasingUi(PurchaseOrderService orders, ProductService products, StockQueryService query, WarehouseService warehouses) {
        this.orders = orders;
        this.products = products;
        this.query = query;
        this.warehouses = warehouses;
    }

    @GetMapping("/compras")
    String list(@RequestParam(required = false) PoStatus status, Model m) {
        m.addAttribute("page", "purchasing");
        m.addAttribute("orders", orders.recent(status));
        m.addAttribute("status", status == null ? "" : status.name());
        m.addAttribute("statuses", PoStatus.values());
        m.addAttribute("lowCount", query.lowStock().size());
        return "compras";
    }

    /** Cria um rascunho com tudo que está no ponto de reposição, já na quantidade sugerida. */
    @PostMapping("/compras/sugerir")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    String suggest(@RequestParam(defaultValue = "Fornecedor a definir") String supplier, Authentication auth, RedirectAttributes ra) {
        var low = query.lowStock().stream().filter(i -> i.suggestedQuantity().signum() > 0).toList();
        if (low.isEmpty()) {
            ra.addFlashAttribute("error", "Nenhum produto abaixo do ponto de reposição tem quantidade de compra sugerida.");
            return "redirect:/compras";
        }
        Map<Long, Product> byId = low.stream().map(i -> products.get(i.productId())).collect(Collectors.toMap(Product::getId, Function.identity()));
        List<PurchaseOrderService.NewLine> lines = new ArrayList<>();
        for (var i : low) lines.add(new PurchaseOrderService.NewLine(i.productId(), i.suggestedQuantity(), byId.get(i.productId()).getUnitCostCents()));
        return UiSupport.run(ra, "Rascunho criado com " + lines.size() + " itens abaixo do ponto de reposição.", "/compras",
                () -> orders.create(supplier, "Gerado a partir dos itens abaixo do ponto de reposição", lines, auth.getName()));
    }

    @GetMapping("/compras/{id}")
    String detail(@PathVariable Long id, Model m) {
        PurchaseOrder po = orders.get(id);
        Map<Long, Product> byId = po.getLines().stream().map(l -> products.get(l.getProductId()))
                .collect(Collectors.toMap(Product::getId, Function.identity(), (a, b) -> a));
        m.addAttribute("page", "purchasing");
        m.addAttribute("po", po);
        m.addAttribute("productsById", byId);
        m.addAttribute("warehouses", warehouses.listActive());
        return "compra";
    }

    @PostMapping("/compras/{id}/enviar")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    String send(@PathVariable Long id, RedirectAttributes ra) {
        return UiSupport.run(ra, "Pedido enviado ao fornecedor.", "/compras/" + id, () -> orders.send(id));
    }

    @PostMapping("/compras/{id}/cancelar")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    String cancel(@PathVariable Long id, RedirectAttributes ra) {
        return UiSupport.run(ra, "Pedido cancelado.", "/compras/" + id, () -> orders.cancel(id));
    }

    @PostMapping("/compras/{id}/receber")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    String receive(@PathVariable Long id, @RequestParam Long warehouseId, @RequestParam Long lineId,
                   @RequestParam BigDecimal quantity, @RequestParam(required = false) String lotCode,
                   @RequestParam(required = false) LocalDate expiresOn, Authentication auth, RedirectAttributes ra) {
        return UiSupport.run(ra, "Recebimento registrado e estoque atualizado.", "/compras/" + id, () -> orders.receive(
                id, warehouseId, List.of(new PurchaseOrderService.ReceiptLine(lineId, quantity, lotCode, expiresOn)), auth.getName()));
    }

    // ---- produtos ------------------------------------------------------------------

    @GetMapping("/produtos")
    String productList(@RequestParam(required = false) String q, Model m) {
        m.addAttribute("page", "products");
        m.addAttribute("items", products.search(q, null, 0, 100).getContent());
        m.addAttribute("q", q == null ? "" : q);
        m.addAttribute("units", Unit.values());
        return "produtos";
    }

    @PostMapping("/produtos")
    @PreAuthorize("hasRole('ADMIN')")
    String createProduct(@RequestParam String sku, @RequestParam String name, @RequestParam String category, @RequestParam Unit unit,
                         @RequestParam(defaultValue = "0") BigDecimal unitCost, @RequestParam(defaultValue = "0") BigDecimal reorderPoint,
                         @RequestParam(defaultValue = "0") BigDecimal reorderQuantity,
                         @RequestParam(defaultValue = "false") boolean tracksLots, RedirectAttributes ra) {
        long cents = unitCost.multiply(BigDecimal.valueOf(100)).setScale(0, java.math.RoundingMode.HALF_UP).longValue();
        return UiSupport.run(ra, "Produto cadastrado.", "/produtos", () -> products.create(new ProductService.Draft(
                sku, name, category, unit, cents, reorderPoint, reorderQuantity, tracksLots)));
    }
}
