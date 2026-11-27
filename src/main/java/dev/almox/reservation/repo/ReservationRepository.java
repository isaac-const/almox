package dev.almox.reservation.repo;

import dev.almox.reservation.domain.Reservation;
import dev.almox.reservation.domain.ReservationStatus;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {
    boolean existsByOrderRefAndProductIdAndWarehouseIdAndStatus(String orderRef, Long productId, Long warehouseId, ReservationStatus status);

    @Query("select r.productId from Reservation r where r.id = :id")
    java.util.Optional<Long> findProductId(@Param("id") Long id);

    @Query("select r.id from Reservation r where r.status = 'ACTIVE' and r.expiresAt < :now order by r.expiresAt")
    List<Long> findDueIds(@Param("now") Instant now);

    List<Reservation> findTop100ByOrderByIdDesc();

    List<Reservation> findTop100ByStatusOrderByIdDesc(ReservationStatus status);
}
