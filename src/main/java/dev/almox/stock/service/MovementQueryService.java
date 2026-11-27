package dev.almox.stock.service;

import dev.almox.stock.domain.MovementType;
import dev.almox.stock.domain.StockMovement;
import dev.almox.stock.repo.StockMovementRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MovementQueryService {
    public record Filter(Long productId, Long warehouseId, MovementType type, Instant from, Instant to, String reference) {}

    private final StockMovementRepository movements;

    public MovementQueryService(StockMovementRepository movements) {
        this.movements = movements;
    }

    @Transactional(readOnly = true)
    public Page<StockMovement> search(Filter f, int page, int size) {
        Specification<StockMovement> spec = (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            if (f.productId() != null) ps.add(cb.equal(root.get("productId"), f.productId()));
            if (f.warehouseId() != null) ps.add(cb.equal(root.get("warehouseId"), f.warehouseId()));
            if (f.type() != null) ps.add(cb.equal(root.get("type"), f.type()));
            if (f.from() != null) ps.add(cb.greaterThanOrEqualTo(root.get("createdAt"), f.from()));
            if (f.to() != null) ps.add(cb.lessThan(root.get("createdAt"), f.to()));
            if (f.reference() != null && !f.reference().isBlank()) ps.add(cb.equal(root.get("reference"), f.reference().trim()));
            return cb.and(ps.toArray(new Predicate[0]));
        };
        return movements.findAll(spec, PageRequest.of(page, Math.min(size, 200), Sort.by(Sort.Direction.DESC, "id")));
    }
}
