package dev.almox.purchasing.api;

import dev.almox.purchasing.domain.PoStatus;
import dev.almox.purchasing.domain.PurchaseOrder;
import dev.almox.purchasing.service.PurchaseOrderService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/purchase-orders")
public class PurchaseOrderController {
    private final PurchaseOrderService service;

    public PurchaseOrderController(PurchaseOrderService service) {
        this.service = service;
    }

    public record LineRequest(@NotNull Long productId, @NotNull @DecimalMin("0.001") BigDecimal quantity, @Min(0) long unitCostCents) {}

    public record CreateRequest(@NotBlank @Size(max = 160) String supplier, @Size(max = 300) String notes,
                                @NotEmpty @Valid List<LineRequest> lines) {}

    public record ReceiptLineRequest(@NotNull Long lineId, @NotNull @DecimalMin("0.001") BigDecimal quantity,
                                     @Size(max = 60) String lotCode, LocalDate expiresOn) {}

    public record ReceiveRequest(@NotNull Long warehouseId, @NotEmpty @Valid List<ReceiptLineRequest> lines) {}

    public record LineResponse(Long id, Long productId, BigDecimal orderedQty, BigDecimal receivedQty, BigDecimal pendingQty, long unitCostCents) {}

    public record OrderResponse(Long id, String number, String supplier, PoStatus status, String notes, long totalCents,
                                Instant createdAt, Instant sentAt, List<LineResponse> lines) {
        static OrderResponse of(PurchaseOrder po) {
            return new OrderResponse(po.getId(), po.getNumber(), po.getSupplier(), po.getStatus(), po.getNotes(), po.totalCents(),
                    po.getCreatedAt(), po.getSentAt(),
                    po.getLines().stream().map(l -> new LineResponse(l.getId(), l.getProductId(), l.getOrderedQty(),
                            l.getReceivedQty(), l.pending(), l.getUnitCostCents())).toList());
        }
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    public ResponseEntity<OrderResponse> create(@Valid @RequestBody CreateRequest r, Authentication auth) {
        PurchaseOrder po = service.create(r.supplier(), r.notes(),
                r.lines().stream().map(l -> new PurchaseOrderService.NewLine(l.productId(), l.quantity(), l.unitCostCents())).toList(),
                auth.getName());
        return ResponseEntity.created(URI.create("/api/v1/purchase-orders/" + po.getId())).body(OrderResponse.of(po));
    }

    @GetMapping
    public List<OrderResponse> list(@RequestParam(required = false) PoStatus status) {
        return service.recent(status).stream().map(OrderResponse::of).toList();
    }

    @GetMapping("/{id}")
    public OrderResponse get(@PathVariable Long id) {
        return OrderResponse.of(service.get(id));
    }

    @PostMapping("/{id}/send")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    public OrderResponse send(@PathVariable Long id) {
        return OrderResponse.of(service.send(id));
    }

    @PostMapping("/{id}/receipts")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    @Operation(summary = "Receber mercadoria (total ou parcial)", description = "Cada linha vira uma entrada no estoque. Não aceita receber mais que o pendente.")
    public OrderResponse receive(@PathVariable Long id, @Valid @RequestBody ReceiveRequest r, Authentication auth) {
        return OrderResponse.of(service.receive(id, r.warehouseId(),
                r.lines().stream().map(l -> new PurchaseOrderService.ReceiptLine(l.lineId(), l.quantity(), l.lotCode(), l.expiresOn())).toList(),
                auth.getName()));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    public OrderResponse cancel(@PathVariable Long id) {
        return OrderResponse.of(service.cancel(id));
    }
}
