package dev.almox.warehouse.service;

import dev.almox.common.DomainException;
import dev.almox.warehouse.domain.Warehouse;
import dev.almox.warehouse.repo.WarehouseRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WarehouseService {
    private final WarehouseRepository warehouses;

    public WarehouseService(WarehouseRepository warehouses) {
        this.warehouses = warehouses;
    }

    @Transactional
    public Warehouse create(String code, String name) {
        if (warehouses.existsByCodeIgnoreCase(code.trim())) {
            throw new DomainException.Conflict("Já existe um depósito com o código " + code.trim().toUpperCase());
        }
        return warehouses.save(new Warehouse(code, name));
    }

    @Transactional(readOnly = true)
    public Warehouse get(Long id) {
        return warehouses.findById(id).orElseThrow(() -> new DomainException.NotFound("Depósito"));
    }

    /** Depósito que aceita movimentações (ativo). */
    @Transactional(readOnly = true)
    public Warehouse requireActive(Long id) {
        Warehouse w = get(id);
        if (!w.isActive()) {
            throw new DomainException.BusinessRule("O depósito " + w.getCode() + " está inativo");
        }
        return w;
    }

    @Transactional(readOnly = true)
    public List<Warehouse> listActive() {
        return warehouses.findByActiveTrueOrderByCode();
    }
}
