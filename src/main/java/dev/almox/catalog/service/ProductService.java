package dev.almox.catalog.service;

import dev.almox.catalog.domain.Product;
import dev.almox.catalog.domain.Unit;
import dev.almox.catalog.repo.ProductRepository;
import dev.almox.common.DomainException;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductService {
    private final ProductRepository products;
    private final List<ProductDeactivationGuard> guards;
    private final Clock clock;

    public ProductService(ProductRepository products, List<ProductDeactivationGuard> guards, Clock clock) {
        this.products = products;
        this.guards = guards;
        this.clock = clock;
    }

    public record Draft(String sku, String name, String category, Unit unit, long unitCostCents,
                        BigDecimal reorderPoint, BigDecimal reorderQuantity, boolean tracksLots) {}

    @Transactional
    public Product create(Draft d) {
        if (products.existsBySkuIgnoreCase(d.sku().trim())) {
            throw new DomainException.Conflict("Já existe um produto com o SKU " + d.sku().trim().toUpperCase());
        }
        Product p = new Product(d.sku(), d.name(), d.category(), d.unit(), clock.instant());
        p.update(d.name(), d.category(), d.unit(), d.unitCostCents(), d.reorderPoint(), d.reorderQuantity(),
                d.tracksLots(), clock.instant());
        return products.save(p);
    }

    @Transactional
    public Product update(Long id, Draft d) {
        Product p = get(id);
        p.update(d.name(), d.category(), d.unit(), d.unitCostCents(), d.reorderPoint(), d.reorderQuantity(),
                d.tracksLots(), clock.instant());
        return p;
    }

    @Transactional
    public void deactivate(Long id) {
        Product p = products.findByIdForUpdate(id).orElseThrow(() -> new DomainException.NotFound("Produto"));
        guards.forEach(g -> g.check(p));
        p.deactivate(clock.instant());
    }

    @Transactional(readOnly = true)
    public Product get(Long id) {
        return products.findById(id).orElseThrow(() -> new DomainException.NotFound("Produto"));
    }

    @Transactional(readOnly = true)
    public Page<Product> search(String q, String category, int page, int size) {
        String term = q == null || q.isBlank() ? null : q.trim();
        String cat = category == null || category.isBlank() ? null : category;
        return products.search(term, cat, PageRequest.of(page, Math.min(size, 100), Sort.by("name")));
    }

    @Transactional(readOnly = true)
    public List<String> categories() {
        return products.categories();
    }
}
