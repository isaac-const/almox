package dev.almox.stock.api;

import dev.almox.idempotency.IdempotencyService;
import dev.almox.stock.domain.MovementType;
import dev.almox.stock.domain.StockMovement;
import dev.almox.stock.service.MovementQueryService;
import dev.almox.stock.service.StockService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/movements")
public class MovementController {
    private static final String KEY = "Idempotency-Key";

    private final StockService stock;
    private final MovementQueryService query;
    private final IdempotencyService idempotency;

    public MovementController(StockService stock, MovementQueryService query, IdempotencyService idempotency) {
        this.stock = stock;
        this.query = query;
        this.idempotency = idempotency;
    }

    public record ReceiptRequest(@NotNull Long productId, @NotNull Long warehouseId,
                                 @NotNull @DecimalMin(value = "0.001") BigDecimal quantity,
                                 @Size(max = 60) String lotCode, LocalDate expiresOn,
                                 @Size(max = 200) String reason, @Size(max = 80) String reference) {}

    public record IssueRequest(@NotNull Long productId, @NotNull Long warehouseId,
                               @NotNull @DecimalMin(value = "0.001") BigDecimal quantity,
                               @Size(max = 200) String reason, @Size(max = 80) String reference) {}

    public record TransferRequest(@NotNull Long productId, @NotNull Long fromWarehouseId, @NotNull Long toWarehouseId,
                                  @NotNull @DecimalMin(value = "0.001") BigDecimal quantity, @Size(max = 200) String reason) {}

    public record AdjustmentRequest(@NotNull Long productId, @NotNull Long warehouseId, Long lotId,
                                    @NotNull @DecimalMin("0") BigDecimal countedQuantity,
                                    @NotNull @Size(min = 3, max = 200) String reason) {}

    public record MovementResponse(Long id, Long productId, Long warehouseId, Long lotId, MovementType type,
                                   BigDecimal quantity, String reason, String reference, UUID transferGroup,
                                   String createdBy, Instant createdAt) {
        public static MovementResponse of(StockMovement m) {
            return new MovementResponse(m.getId(), m.getProductId(), m.getWarehouseId(), m.getLotId(), m.getType(),
                    m.getQuantity(), m.getReason(), m.getReference(), m.getTransferGroup(), m.getCreatedBy(), m.getCreatedAt());
        }
    }

    /** Uma operação pode gerar vários movimentos (um por lote consumido, por exemplo). */
    public record MovementBatch(List<MovementResponse> movements) {
        static MovementBatch of(List<StockMovement> ms) {
            return new MovementBatch(ms.stream().map(MovementResponse::of).toList());
        }
    }

    public record PageResponse(List<MovementResponse> items, int page, int size, long total) {}

    @PostMapping("/receipts") @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    @Operation(summary = "Entrada de mercadoria", description = "Produtos com controle de lote exigem o código do lote.")
    public MovementBatch receipt(@Parameter(description = "Repetir a mesma chave devolve a resposta original") @RequestHeader(value = KEY, required = false) String key,
                                 @Valid @RequestBody ReceiptRequest r, Authentication auth) {
        return idempotency.execute(key, r, MovementBatch.class, () -> MovementBatch.of(stock.receive(
                new StockService.Receipt(r.productId(), r.warehouseId(), r.quantity(), r.lotCode(), r.expiresOn(),
                        r.reason(), r.reference(), auth.getName()))));
    }

    @PostMapping("/issues") @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    @Operation(summary = "Saída de mercadoria (FEFO)", description = "Sai primeiro o lote que vence primeiro. Lotes vencidos e saldo reservado não saem.")
    public MovementBatch issue(@RequestHeader(value = KEY, required = false) String key,
                               @Valid @RequestBody IssueRequest r, Authentication auth) {
        return idempotency.execute(key, r, MovementBatch.class, () -> MovementBatch.of(stock.issue(
                new StockService.Issue(r.productId(), r.warehouseId(), r.quantity(), r.reason(), r.reference(), auth.getName()))));
    }

    @PostMapping("/transfers") @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    @Operation(summary = "Transferência entre depósitos", description = "Gera saída e entrada ligadas pelo mesmo transferGroup, preservando o lote.")
    public MovementBatch transfer(@RequestHeader(value = KEY, required = false) String key,
                                  @Valid @RequestBody TransferRequest r, Authentication auth) {
        return idempotency.execute(key, r, MovementBatch.class, () -> MovementBatch.of(stock.transfer(
                new StockService.Transfer(r.productId(), r.fromWarehouseId(), r.toWarehouseId(), r.quantity(), r.reason(), auth.getName()))));
    }

    @PostMapping("/adjustments") @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    @Operation(summary = "Ajuste por contagem de inventário", description = "Informe a quantidade contada; o sistema grava a diferença. O motivo é obrigatório.")
    public MovementBatch adjustment(@RequestHeader(value = KEY, required = false) String key,
                                    @Valid @RequestBody AdjustmentRequest r, Authentication auth) {
        return idempotency.execute(key, r, MovementBatch.class, () -> MovementBatch.of(stock.adjust(
                new StockService.Count(r.productId(), r.warehouseId(), r.lotId(), r.countedQuantity(), r.reason(), auth.getName()))));
    }

    @GetMapping
    @Operation(summary = "Livro de movimentações", description = "Mais recentes primeiro. Filtros opcionais.")
    public PageResponse list(@RequestParam(required = false) Long productId, @RequestParam(required = false) Long warehouseId,
                             @RequestParam(required = false) MovementType type,
                             @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to,
                             @RequestParam(required = false) String reference,
                             @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        var result = query.search(new MovementQueryService.Filter(productId, warehouseId, type, from, to, reference),
                Math.max(page, 0), Math.max(size, 1));
        return new PageResponse(result.map(MovementResponse::of).getContent(), result.getNumber(), result.getSize(), result.getTotalElements());
    }
}
