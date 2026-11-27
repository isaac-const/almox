package dev.almox.web;

import dev.almox.catalog.service.ProductService;
import dev.almox.reservation.domain.ReservationStatus;
import dev.almox.reservation.service.ReservationService;
import dev.almox.stock.domain.MovementType;
import dev.almox.stock.service.StockQueryService;
import dev.almox.stock.service.StockService;
import dev.almox.warehouse.service.WarehouseService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Telas de movimentação e reserva. As regras vivem nos serviços; aqui só se traduz formulário em chamada. */
@Controller
public class OperationsUi {
    private final StockService stock;
    private final StockQueryService query;
    private final ProductService products;
    private final WarehouseService warehouses;
    private final ReservationService reservations;

    public OperationsUi(StockService stock, StockQueryService query, ProductService products, WarehouseService warehouses,
                        ReservationService reservations) {
        this.stock = stock;
        this.query = query;
        this.products = products;
        this.warehouses = warehouses;
        this.reservations = reservations;
    }

    @GetMapping("/movimentacoes")
    String ledger(@RequestParam(required = false) String type, @RequestParam(required = false) Long product, Model m) {
        m.addAttribute("page", "ledger");
        m.addAttribute("rows", query.ledger(product, type, 100));
        m.addAttribute("type", type == null ? "" : type);
        m.addAttribute("product", product);
        m.addAttribute("types", MovementType.values());
        m.addAttribute("warehouses", warehouses.listActive());
        m.addAttribute("productOptions", products.search(null, null, 0, 100).getContent());
        return "movimentacoes";
    }

    @PostMapping("/movimentacoes/entrada")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    String receipt(@RequestParam Long productId, @RequestParam Long warehouseId, @RequestParam BigDecimal quantity,
                   @RequestParam(required = false) String lotCode, @RequestParam(required = false) LocalDate expiresOn,
                   @RequestParam(required = false) String reference, @RequestParam(required = false) String back,
                   Authentication auth, RedirectAttributes ra) {
        return UiSupport.run(ra, "Entrada registrada.", target(back), () -> stock.receive(new StockService.Receipt(
                productId, warehouseId, quantity, lotCode, expiresOn, "Entrada manual", reference, auth.getName())));
    }

    @PostMapping("/movimentacoes/saida")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    String issue(@RequestParam Long productId, @RequestParam Long warehouseId, @RequestParam BigDecimal quantity,
                 @RequestParam(required = false) String reason, @RequestParam(required = false) String reference,
                 @RequestParam(required = false) String back, Authentication auth, RedirectAttributes ra) {
        return UiSupport.run(ra, "Saída registrada.", target(back), () -> stock.issue(new StockService.Issue(
                productId, warehouseId, quantity, reason, reference, auth.getName())));
    }

    @PostMapping("/movimentacoes/transferencia")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    String transfer(@RequestParam Long productId, @RequestParam Long fromWarehouseId, @RequestParam Long toWarehouseId,
                    @RequestParam BigDecimal quantity, @RequestParam(required = false) String back,
                    Authentication auth, RedirectAttributes ra) {
        return UiSupport.run(ra, "Transferência registrada.", target(back), () -> stock.transfer(new StockService.Transfer(
                productId, fromWarehouseId, toWarehouseId, quantity, "Transferência entre depósitos", auth.getName())));
    }

    @PostMapping("/movimentacoes/ajuste")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    String adjust(@RequestParam Long productId, @RequestParam Long warehouseId, @RequestParam(required = false) Long lotId,
                  @RequestParam BigDecimal countedQuantity, @RequestParam String reason,
                  @RequestParam(required = false) String back, Authentication auth, RedirectAttributes ra) {
        return UiSupport.run(ra, "Ajuste registrado.", target(back), () -> stock.adjust(new StockService.Count(
                productId, warehouseId, lotId, countedQuantity, reason, auth.getName())));
    }

    private static String target(String back) {
        return back != null && back.startsWith("/") && !back.startsWith("//") ? back : "/movimentacoes";
    }

    // ---- reservas ------------------------------------------------------------------

    @GetMapping("/reservas")
    String reservationList(@RequestParam(required = false) ReservationStatus status, Model m) {
        m.addAttribute("page", "reservations");
        List<ReservationRow> rows = reservations.recent(status).stream().map(r -> new ReservationRow(r,
                products.get(r.getProductId()).getSku() + " · " + products.get(r.getProductId()).getName(),
                warehouses.get(r.getWarehouseId()).getCode())).toList();
        m.addAttribute("rows", rows);
        m.addAttribute("status", status == null ? "" : status.name());
        m.addAttribute("statuses", ReservationStatus.values());
        m.addAttribute("warehouses", warehouses.listActive());
        m.addAttribute("productOptions", products.search(null, null, 0, 100).getContent());
        return "reservas";
    }

    public record ReservationRow(dev.almox.reservation.domain.Reservation r, String product, String warehouse) {}

    @PostMapping("/reservas")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    String reserve(@RequestParam String orderRef, @RequestParam Long productId, @RequestParam Long warehouseId,
                   @RequestParam BigDecimal quantity, @RequestParam(defaultValue = "60") int ttlMinutes,
                   Authentication auth, RedirectAttributes ra) {
        return UiSupport.run(ra, "Reserva criada.", "/reservas", () -> reservations.reserve(orderRef, productId, warehouseId,
                quantity, Duration.ofMinutes(ttlMinutes), auth.getName()));
    }

    @PostMapping("/reservas/{id}/cumprir")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    String fulfill(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        return UiSupport.run(ra, "Reserva cumprida: saída registrada.", "/reservas", () -> reservations.fulfill(id, auth.getName()));
    }

    @PostMapping("/reservas/{id}/cancelar")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    String cancel(@PathVariable Long id, RedirectAttributes ra) {
        return UiSupport.run(ra, "Reserva cancelada: estoque liberado.", "/reservas", () -> reservations.cancel(id));
    }
}
