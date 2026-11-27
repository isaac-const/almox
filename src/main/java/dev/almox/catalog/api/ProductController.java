package dev.almox.catalog.api;

import dev.almox.catalog.domain.Product;
import dev.almox.catalog.domain.Unit;
import dev.almox.catalog.service.ProductService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/products")
public class ProductController {
    private final ProductService service;

    public ProductController(ProductService service) {
        this.service = service;
    }

    public record ProductRequest(
            @NotBlank @Size(max = 40) String sku,
            @NotBlank @Size(max = 160) String name,
            @NotBlank @Size(max = 60) String category,
            @NotNull Unit unit,
            @Min(0) long unitCostCents,
            @NotNull @DecimalMin("0") BigDecimal reorderPoint,
            @NotNull @DecimalMin("0") BigDecimal reorderQuantity,
            boolean tracksLots) {
        ProductService.Draft toDraft() {
            return new ProductService.Draft(sku, name, category, unit, unitCostCents, reorderPoint, reorderQuantity, tracksLots);
        }
    }

    public record ProductResponse(Long id, String sku, String name, String category, Unit unit, long unitCostCents,
                                  BigDecimal reorderPoint, BigDecimal reorderQuantity, boolean tracksLots, boolean active) {
        static ProductResponse of(Product p) {
            return new ProductResponse(p.getId(), p.getSku(), p.getName(), p.getCategory(), p.getUnit(),
                    p.getUnitCostCents(), p.getReorderPoint(), p.getReorderQuantity(), p.isTracksLots(), p.isActive());
        }
    }

    public record PageResponse<T>(List<T> items, int page, int size, long total) {}

    @GetMapping
    public PageResponse<ProductResponse> search(@RequestParam(required = false) String q,
                                                @RequestParam(required = false) String category,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        var result = service.search(q, category, Math.max(page, 0), Math.max(size, 1));
        return new PageResponse<>(result.map(ProductResponse::of).getContent(), result.getNumber(),
                result.getSize(), result.getTotalElements());
    }

    @GetMapping("/{id}")
    public ProductResponse get(@PathVariable Long id) {
        return ProductResponse.of(service.get(id));
    }

    @PostMapping
    public ResponseEntity<ProductResponse> create(@Valid @RequestBody ProductRequest req) {
        Product p = service.create(req.toDraft());
        return ResponseEntity.created(URI.create("/api/v1/products/" + p.getId())).body(ProductResponse.of(p));
    }

    @PutMapping("/{id}")
    public ProductResponse update(@PathVariable Long id, @Valid @RequestBody ProductRequest req) {
        return ProductResponse.of(service.update(id, req.toDraft()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivate(@PathVariable Long id) {
        service.deactivate(id);
        return ResponseEntity.noContent().build();
    }
}
