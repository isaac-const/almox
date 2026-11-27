package dev.almox.warehouse.api;

import dev.almox.warehouse.domain.Warehouse;
import dev.almox.warehouse.service.WarehouseService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/warehouses")
public class WarehouseController {
    private final WarehouseService service;

    public WarehouseController(WarehouseService service) {
        this.service = service;
    }

    public record WarehouseRequest(@NotBlank @Size(max = 20) String code, @NotBlank @Size(max = 120) String name) {}

    public record WarehouseResponse(Long id, String code, String name, boolean active) {
        static WarehouseResponse of(Warehouse w) {
            return new WarehouseResponse(w.getId(), w.getCode(), w.getName(), w.isActive());
        }
    }

    @GetMapping
    public List<WarehouseResponse> list() {
        return service.listActive().stream().map(WarehouseResponse::of).toList();
    }

    @PostMapping
    public ResponseEntity<WarehouseResponse> create(@Valid @RequestBody WarehouseRequest req) {
        Warehouse w = service.create(req.code(), req.name());
        return ResponseEntity.created(URI.create("/api/v1/warehouses/" + w.getId())).body(WarehouseResponse.of(w));
    }
}
