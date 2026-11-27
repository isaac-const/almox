package dev.almox.stock.repo;

import dev.almox.stock.domain.StockBalance;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockBalanceRepository extends JpaRepository<StockBalance, Long> {

    @Query("""
            select b from StockBalance b
            where b.productId = :productId and b.warehouseId = :warehouseId
              and ((:lotId is null and b.lotId is null) or b.lotId = :lotId)
            """)
    Optional<StockBalance> findByKey(@Param("productId") Long productId, @Param("warehouseId") Long warehouseId,
                                     @Param("lotId") Long lotId);

    /**
     * Saldos com algo disponível, na ordem de saída FEFO (first expired, first out): o lote que vence primeiro
     * sai primeiro; lotes sem validade por último. Lotes vencidos nunca saem.
     */
    @Query("""
            select b from StockBalance b left join Lot l on l.id = b.lotId
            where b.productId = :productId and b.warehouseId = :warehouseId
              and b.onHand > b.reserved
              and (l.id is null or l.expiresOn is null or l.expiresOn >= :today)
            order by case when l.expiresOn is null then 1 else 0 end, l.expiresOn, b.id
            """)
    List<StockBalance> findFefoCandidates(@Param("productId") Long productId, @Param("warehouseId") Long warehouseId,
                                          @Param("today") LocalDate today);

    @Query("select coalesce(sum(b.onHand), 0) from StockBalance b where b.productId = :productId")
    BigDecimal totalOnHand(@Param("productId") Long productId);

    @Query("select coalesce(sum(b.onHand - b.reserved), 0) from StockBalance b where b.productId = :productId")
    BigDecimal totalAvailable(@Param("productId") Long productId);

    @Query("select coalesce(sum(b.reserved), 0) from StockBalance b where b.productId = :productId")
    BigDecimal totalReserved(@Param("productId") Long productId);

    List<StockBalance> findByProductId(Long productId);
}
