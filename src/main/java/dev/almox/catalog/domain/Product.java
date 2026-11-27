package dev.almox.catalog.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "products")
public class Product {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true, length = 40)
    private String sku;
    @Column(nullable = false, length = 160)
    private String name;
    @Column(nullable = false, length = 60)
    private String category;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 8)
    private Unit unit;
    @Column(name = "unit_cost_cents", nullable = false)
    private long unitCostCents;
    @Column(name = "reorder_point", nullable = false, precision = 18, scale = 3)
    private BigDecimal reorderPoint = BigDecimal.ZERO;
    @Column(name = "reorder_quantity", nullable = false, precision = 18, scale = 3)
    private BigDecimal reorderQuantity = BigDecimal.ZERO;
    @Column(name = "tracks_lots", nullable = false)
    private boolean tracksLots;
    @Column(nullable = false)
    private boolean active = true;
    @Column(name = "low_stock_notified", nullable = false)
    private boolean lowStockNotified;
    @Version
    private long version;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Product() {}

    public Product(String sku, String name, String category, Unit unit, Instant now) {
        this.sku = sku.trim().toUpperCase();
        this.name = name.trim();
        this.category = category.trim();
        this.unit = unit;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void update(String name, String category, Unit unit, long unitCostCents, BigDecimal reorderPoint,
                       BigDecimal reorderQuantity, boolean tracksLots, Instant now) {
        this.name = name.trim();
        this.category = category.trim();
        this.unit = unit;
        this.unitCostCents = unitCostCents;
        this.reorderPoint = reorderPoint;
        this.reorderQuantity = reorderQuantity;
        this.tracksLots = tracksLots;
        this.updatedAt = now;
    }

    public void deactivate(Instant now) { this.active = false; this.updatedAt = now; }
    public void markLowStockNotified(boolean v) { this.lowStockNotified = v; }

    public Long getId() { return id; }
    public String getSku() { return sku; }
    public String getName() { return name; }
    public String getCategory() { return category; }
    public Unit getUnit() { return unit; }
    public long getUnitCostCents() { return unitCostCents; }
    public BigDecimal getReorderPoint() { return reorderPoint; }
    public BigDecimal getReorderQuantity() { return reorderQuantity; }
    public boolean isTracksLots() { return tracksLots; }
    public boolean isActive() { return active; }
    public boolean isLowStockNotified() { return lowStockNotified; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
