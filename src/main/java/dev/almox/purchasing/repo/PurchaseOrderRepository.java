package dev.almox.purchasing.repo;

import dev.almox.purchasing.domain.PoStatus;
import dev.almox.purchasing.domain.PurchaseOrder;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select po from PurchaseOrder po where po.id = :id")
    Optional<PurchaseOrder> findByIdForUpdate(@Param("id") Long id);

    List<PurchaseOrder> findTop100ByOrderByIdDesc();

    List<PurchaseOrder> findTop100ByStatusOrderByIdDesc(PoStatus status);
}
