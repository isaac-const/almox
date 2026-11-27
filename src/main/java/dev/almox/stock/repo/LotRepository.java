package dev.almox.stock.repo;

import dev.almox.stock.domain.Lot;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LotRepository extends JpaRepository<Lot, Long> {
    Optional<Lot> findByProductIdAndCode(Long productId, String code);

    List<Lot> findByIdIn(java.util.Collection<Long> ids);
}
