package dev.almox.stock.service;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Confere se cada saldo materializado bate com a soma do livro de movimentações. O livro é a fonte da verdade;
 * qualquer divergência indica bug ou intervenção manual no banco.
 */
@Service
public class ReconciliationService {
    public record Divergence(long balanceId, long productId, long warehouseId, Long lotId, BigDecimal onHand, BigDecimal ledger) {}

    private final JdbcClient jdbc;

    public ReconciliationService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<Divergence> check() {
        return jdbc.sql("""
                select b.id, b.product_id, b.warehouse_id, b.lot_id, b.on_hand,
                       coalesce(sum(case when m.type in ('RECEIPT','TRANSFER_IN','ADJUSTMENT_IN')
                                         then m.quantity else -m.quantity end), 0) as ledger
                from stock_balances b
                left join stock_movements m
                  on m.product_id = b.product_id and m.warehouse_id = b.warehouse_id
                 and coalesce(m.lot_id, 0) = coalesce(b.lot_id, 0)
                group by b.id
                having b.on_hand <> coalesce(sum(case when m.type in ('RECEIPT','TRANSFER_IN','ADJUSTMENT_IN')
                                                      then m.quantity else -m.quantity end), 0)
                order by b.id
                """)
                .query((rs, n) -> new Divergence(rs.getLong("id"), rs.getLong("product_id"), rs.getLong("warehouse_id"),
                        (Long) rs.getObject("lot_id"), rs.getBigDecimal("on_hand"), rs.getBigDecimal("ledger")))
                .list();
    }
}
