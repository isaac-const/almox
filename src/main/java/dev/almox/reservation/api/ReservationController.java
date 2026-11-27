package dev.almox.reservation.api;

import dev.almox.reservation.domain.Reservation;
import dev.almox.reservation.domain.ReservationStatus;
import dev.almox.reservation.service.ReservationService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/reservations")
public class ReservationController {
    private final ReservationService service;

    public ReservationController(ReservationService service) {
        this.service = service;
    }

    public record ReserveRequest(@NotBlank @Size(max = 80) String orderRef, @NotNull Long productId, @NotNull Long warehouseId,
                                 @NotNull @DecimalMin("0.001") BigDecimal quantity,
                                 @Min(1) @Max(10080) Integer ttlMinutes) {}

    public record ReservationResponse(Long id, String orderRef, Long productId, Long warehouseId, BigDecimal quantity,
                                      ReservationStatus status, Instant expiresAt, String createdBy, int lots) {
        static ReservationResponse of(Reservation r) {
            return new ReservationResponse(r.getId(), r.getOrderRef(), r.getProductId(), r.getWarehouseId(), r.getQuantity(),
                    r.getStatus(), r.getExpiresAt(), r.getCreatedBy(), r.getAllocations().size());
        }
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    @Operation(summary = "Reservar estoque para um pedido", description = "Separa o saldo (FEFO) sem tirá-lo do depósito. Expira sozinha na validade informada (padrão 60 min).")
    public ResponseEntity<ReservationResponse> reserve(@Valid @RequestBody ReserveRequest r, Authentication auth) {
        Duration ttl = Duration.ofMinutes(r.ttlMinutes() == null ? 60 : r.ttlMinutes());
        Reservation res = service.reserve(r.orderRef(), r.productId(), r.warehouseId(), r.quantity(), ttl, auth.getName());
        return ResponseEntity.created(URI.create("/api/v1/reservations/" + res.getId())).body(ReservationResponse.of(res));
    }

    @GetMapping
    public List<ReservationResponse> list(@RequestParam(required = false) ReservationStatus status) {
        return service.recent(status).stream().map(ReservationResponse::of).toList();
    }

    @GetMapping("/{id}")
    public ReservationResponse get(@PathVariable Long id) {
        return ReservationResponse.of(service.get(id));
    }

    @PostMapping("/{id}/fulfill")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    @Operation(summary = "Cumprir a reserva: dá baixa no que estava separado")
    public ReservationResponse fulfill(@PathVariable Long id, Authentication auth) {
        return ReservationResponse.of(service.fulfill(id, auth.getName()));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    @Operation(summary = "Cancelar a reserva e liberar o estoque")
    public ReservationResponse cancel(@PathVariable Long id) {
        return ReservationResponse.of(service.cancel(id));
    }
}
