package dev.almox.stock.service;

import java.math.BigDecimal;
import java.sql.Types;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Modelos de leitura (SQL direto): telas e relatórios não precisam passar pelas entidades de escrita. */
@Service
@Transactional(readOnly = true)
public class StockQueryService {
    public static final int EXPIRING_DAYS = 30;

    public enum Status { OK, LOW, OUT }

    public record ProductStock(long productId, String sku, String name, String category, String unit,
                               BigDecimal reorderPoint, BigDecimal reorderQuantity, long unitCostCents,
                               BigDecimal onHand, BigDecimal reserved, LocalDate nextExpiry) {
        public BigDecimal available() { return onHand.subtract(reserved); }

        public Status status() {
            if (onHand.signum() == 0) return Status.OUT;
            if (reorderPoint.signum() > 0 && available().compareTo(reorderPoint) <= 0) return Status.LOW;
            return Status.OK;
        }

        public boolean expiringSoon(LocalDate today) {
            return nextExpiry != null && !nextExpiry.isAfter(today.plusDays(EXPIRING_DAYS));
        }

        public long valueCents() { return onHand.multiply(BigDecimal.valueOf(unitCostCents)).setScale(0, java.math.RoundingMode.HALF_UP).longValue(); }
    }

    public record LotStock(String warehouseCode, String lotCode, LocalDate expiresOn, BigDecimal onHand, BigDecimal reserved) {}

    public record ExpiringLot(String sku, String productName, String lotCode, LocalDate expiresOn, BigDecimal onHand,
                              String warehouseCode, boolean expired) {}

    public record LowStockItem(long productId, String sku, String name, String category, BigDecimal available,
                               BigDecimal reorderPoint, BigDecimal suggestedQuantity) {}

    public record CategoryValue(String category, long valueCents, BigDecimal units) {}

    public record Valuation(long totalCents, List<CategoryValue> byCategory) {}

    public record DayFlow(LocalDate day, BigDecimal in, BigDecimal out, long movements) {}

    public record Kpis(long activeProducts, long totalValueCents, long lowStock, long outOfStock, long expiringLots,
                       long movementsToday) {}

    public record LedgerRow(long id, java.time.Instant at, String type, String sku, String productName, String warehouse,
                            String lot, BigDecimal quantity, String reference, String reason, String user, boolean incoming) {}

    private final JdbcClient jdbc;
    private final Clock clock;

    public StockQueryService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Uma linha por produto, somando os saldos (de um depósito, se informado). */
    public List<ProductStock> overview(String q, Long warehouseId, String category) {
        return jdbc.sql("""
                select p.id, p.sku, p.name, p.category, p.unit, p.reorder_point, p.reorder_quantity, p.unit_cost_cents,
                       coalesce(sum(b.on_hand), 0) as on_hand, coalesce(sum(b.reserved), 0) as reserved,
                       min(l.expires_on) filter (where b.on_hand > 0) as next_expiry
                from products p
                left join stock_balances b on b.product_id = p.id
                     and (cast(:wid as bigint) is null or b.warehouse_id = cast(:wid as bigint))
                left join lots l on l.id = b.lot_id
                where p.active
                  and (:q = '' or p.name ilike '%' || :q || '%' or p.sku ilike '%' || :q || '%')
                  and (:cat = '' or p.category = :cat)
                group by p.id
                order by p.name
                """)
                .param("wid", warehouseId, Types.BIGINT)
                .param("q", q == null ? "" : q.trim())
                .param("cat", category == null ? "" : category)
                .query((rs, n) -> new ProductStock(rs.getLong("id"), rs.getString("sku"), rs.getString("name"),
                        rs.getString("category"), rs.getString("unit"), rs.getBigDecimal("reorder_point"),
                        rs.getBigDecimal("reorder_quantity"), rs.getLong("unit_cost_cents"), rs.getBigDecimal("on_hand"),
                        rs.getBigDecimal("reserved"), rs.getObject("next_expiry", LocalDate.class)))
                .list();
    }

    /** Livro de movimentações já com nomes (produto, depósito, lote), mais recentes primeiro. */
    public List<LedgerRow> ledger(Long productId, String type, int limit) {
        return jdbc.sql("""
                select m.id, m.created_at, m.type, p.sku, p.name, w.code as warehouse, l.code as lot,
                       m.quantity, m.reference, m.reason, m.created_by
                from stock_movements m
                join products p on p.id = m.product_id
                join warehouses w on w.id = m.warehouse_id
                left join lots l on l.id = m.lot_id
                where (cast(:pid as bigint) is null or m.product_id = cast(:pid as bigint))
                  and (:type = '' or m.type = :type)
                order by m.id desc
                limit :limit
                """)
                .param("pid", productId, Types.BIGINT)
                .param("type", type == null ? "" : type)
                .param("limit", Math.min(limit, 500))
                .query((rs, n) -> {
                    String t = rs.getString("type");
                    return new LedgerRow(rs.getLong("id"), rs.getTimestamp("created_at").toInstant(), t, rs.getString("sku"),
                            rs.getString("name"), rs.getString("warehouse"), rs.getString("lot"), rs.getBigDecimal("quantity"),
                            rs.getString("reference"), rs.getString("reason"), rs.getString("created_by"),
                            t.equals("RECEIPT") || t.endsWith("_IN"));
                })
                .list();
    }

    public List<LotStock> lotsOf(long productId) {
        return jdbc.sql("""
                select w.code as warehouse, l.code as lot, l.expires_on, b.on_hand, b.reserved
                from stock_balances b
                join warehouses w on w.id = b.warehouse_id
                left join lots l on l.id = b.lot_id
                where b.product_id = :id and (b.on_hand > 0 or b.reserved > 0)
                order by l.expires_on nulls last, w.code
                """)
                .param("id", productId)
                .query((rs, n) -> new LotStock(rs.getString("warehouse"), rs.getString("lot"),
                        rs.getObject("expires_on", LocalDate.class), rs.getBigDecimal("on_hand"), rs.getBigDecimal("reserved")))
                .list();
    }

    public List<ExpiringLot> expiring(int days) {
        LocalDate today = LocalDate.now(clock);
        return jdbc.sql("""
                select p.sku, p.name, l.code, l.expires_on, sum(b.on_hand) as on_hand, w.code as warehouse
                from stock_balances b
                join lots l on l.id = b.lot_id
                join products p on p.id = b.product_id
                join warehouses w on w.id = b.warehouse_id
                where b.on_hand > 0 and l.expires_on <= :limit
                group by p.sku, p.name, l.code, l.expires_on, w.code
                order by l.expires_on, p.name
                """)
                .param("limit", today.plusDays(days))
                .query((rs, n) -> {
                    LocalDate exp = rs.getObject("expires_on", LocalDate.class);
                    return new ExpiringLot(rs.getString("sku"), rs.getString("name"), rs.getString("code"), exp,
                            rs.getBigDecimal("on_hand"), rs.getString("warehouse"), exp.isBefore(today));
                })
                .list();
    }

    public List<LowStockItem> lowStock() {
        return jdbc.sql("""
                select p.id, p.sku, p.name, p.category, p.reorder_point, p.reorder_quantity,
                       coalesce(sum(b.on_hand - b.reserved), 0) as available
                from products p
                left join stock_balances b on b.product_id = p.id
                where p.active and p.reorder_point > 0
                group by p.id
                having coalesce(sum(b.on_hand - b.reserved), 0) <= p.reorder_point
                order by (coalesce(sum(b.on_hand - b.reserved), 0) / p.reorder_point), p.name
                """)
                .query((rs, n) -> new LowStockItem(rs.getLong("id"), rs.getString("sku"), rs.getString("name"),
                        rs.getString("category"), rs.getBigDecimal("available"), rs.getBigDecimal("reorder_point"),
                        rs.getBigDecimal("reorder_quantity")))
                .list();
    }

    public Valuation valuation() {
        List<CategoryValue> rows = jdbc.sql("""
                select p.category, coalesce(sum(round(b.on_hand * p.unit_cost_cents)), 0)::bigint as value_cents,
                       coalesce(sum(b.on_hand), 0) as units
                from products p left join stock_balances b on b.product_id = p.id
                where p.active group by p.category order by value_cents desc, p.category
                """)
                .query((rs, n) -> new CategoryValue(rs.getString("category"), rs.getLong("value_cents"), rs.getBigDecimal("units")))
                .list();
        return new Valuation(rows.stream().mapToLong(CategoryValue::valueCents).sum(), rows);
    }

    /** Fluxo diário dos últimos {@code days} dias. Transferências não contam: só movem estoque entre depósitos. */
    public List<DayFlow> flowPerDay(int days) {
        LocalDate today = LocalDate.now(clock);
        LocalDate from = today.minusDays(days - 1L);
        var zone = clock.getZone();
        var rows = jdbc.sql("""
                select (created_at at time zone :tz)::date as day,
                       coalesce(sum(quantity) filter (where type in ('RECEIPT','ADJUSTMENT_IN')), 0) as qin,
                       coalesce(sum(quantity) filter (where type in ('ISSUE','ADJUSTMENT_OUT')), 0) as qout,
                       count(*) as n
                from stock_movements
                where (created_at at time zone :tz)::date >= :from
                group by 1
                """)
                .param("tz", zone.getId())
                .param("from", from)
                .query((rs, n) -> new DayFlow(rs.getObject("day", LocalDate.class), rs.getBigDecimal("qin"),
                        rs.getBigDecimal("qout"), rs.getLong("n")))
                .list();
        java.util.Map<LocalDate, DayFlow> byDay = new java.util.HashMap<>();
        rows.forEach(r -> byDay.put(r.day(), r));
        java.util.List<DayFlow> out = new java.util.ArrayList<>();
        for (LocalDate d = from; !d.isAfter(today); d = d.plusDays(1)) {
            out.add(byDay.getOrDefault(d, new DayFlow(d, BigDecimal.ZERO, BigDecimal.ZERO, 0)));
        }
        return out;
    }

    public Kpis kpis() {
        List<ProductStock> all = overview("", null, "");
        LocalDate today = LocalDate.now(clock);
        long low = all.stream().filter(p -> p.status() == Status.LOW).count();
        long out = all.stream().filter(p -> p.status() == Status.OUT).count();
        long value = all.stream().mapToLong(ProductStock::valueCents).sum();
        long expiring = expiring(EXPIRING_DAYS).size();
        long movementsToday = flowPerDay(1).get(0).movements();
        return new Kpis(all.size(), value, low, out, expiring, movementsToday);
    }
}
