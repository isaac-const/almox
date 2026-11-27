package dev.almox.warehouse.repo;

import dev.almox.warehouse.domain.Warehouse;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WarehouseRepository extends JpaRepository<Warehouse, Long> {
    boolean existsByCodeIgnoreCase(String code);

    List<Warehouse> findByActiveTrueOrderByCode();
}
