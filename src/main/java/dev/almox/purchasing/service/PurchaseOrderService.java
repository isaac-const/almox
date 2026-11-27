package dev.almox.purchasing.service;

import dev.almox.catalog.repo.ProductRepository;
import dev.almox.common.DomainException;
import dev.almox.purchasing.domain.PoStatus;
import dev.almox.purchasing.domain.PurchaseOrder;
import dev.almox.purchasing.domain.PurchaseOrderLine;
import dev.almox.purchasing.repo.PurchaseOrderRepository;
import dev.almox.stock.service.StockService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PurchaseOrderService {
    public record NewLine(Long productId, BigDecimal quantity, long unitCostCents) {}

    public record ReceiptLine(Long lineId, BigDecimal quantity, String lotCode, LocalDate expiresOn) {}

    private final PurchaseOrderRepository orders;
    private final ProductRepository products;
    private final StockService stock;
    private final JdbcClient jdbc;
    private final Clock clock;

    public PurchaseOrderService(PurchaseOrderRepository orders, ProductRepository products, StockService stock,
                                JdbcClient jdbc, Clock clock) {
        this.orders = orders;
        this.products = products;
        this.stock = stock;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional
    public PurchaseOrder create(String supplier, String notes, List<NewLine> lines, String user) {
        if (lines == null || lines.isEmpty()) throw new DomainException.BusinessRule("O pedido precisa de ao menos um item");
        long seq = jdbc.sql("select nextval('po_number_seq')").query(Long.class).single();
        String number = "PC-%d-%05d".formatted(Year.now(clock).getValue(), seq);
        PurchaseOrder po = new PurchaseOrder(number, supplier, notes, user, clock.instant());
        for (NewLine l : lines) {
            var p = products.findById(l.productId()).orElseThrow(() -> new DomainException.NotFound("Produto " + l.productId()));
            if (!p.isActive()) throw new DomainException.BusinessRule("O produto " + p.getSku() + " está inativo");
            po.addLine(l.productId(), l.quantity(), l.unitCostCents());
        }
        return orders.save(po);
    }

    @Transactional
    public PurchaseOrder send(Long id) {
        PurchaseOrder po = lock(id);
        po.send(clock.instant());
        return po;
    }

    /**
     * Recebimento (total ou parcial) em um depósito. Cada linha vira uma entrada no livro de estoque,
     * referenciando o número do pedido. Tudo na mesma transação: ou entra tudo ou nada.
     */
    @Transactional
    public PurchaseOrder receive(Long id, Long warehouseId, List<ReceiptLine> receipts, String user) {
        if (receipts == null || receipts.isEmpty()) throw new DomainException.BusinessRule("Informe ao menos uma linha recebida");
        PurchaseOrder po = lock(id);
        po.requireReceivable();
        for (ReceiptLine r : receipts) {
            PurchaseOrderLine line = po.line(r.lineId());
            line.receive(r.quantity());
            stock.receive(new StockService.Receipt(line.getProductId(), warehouseId, r.quantity(), r.lotCode(),
                    r.expiresOn(), "Recebimento de compra", po.getNumber(), user));
        }
        po.refreshStatus();
        return po;
    }

    @Transactional
    public PurchaseOrder cancel(Long id) {
        PurchaseOrder po = lock(id);
        po.cancel();
        return po;
    }

    @Transactional(readOnly = true)
    public PurchaseOrder get(Long id) {
        PurchaseOrder po = orders.findById(id).orElseThrow(() -> new DomainException.NotFound("Pedido de compra"));
        po.getLines().size();
        return po;
    }

    @Transactional(readOnly = true)
    public List<PurchaseOrder> recent(PoStatus status) {
        List<PurchaseOrder> list = status == null ? orders.findTop100ByOrderByIdDesc() : orders.findTop100ByStatusOrderByIdDesc(status);
        list.forEach(p -> p.getLines().size());
        return list;
    }

    private PurchaseOrder lock(Long id) {
        return orders.findByIdForUpdate(id).orElseThrow(() -> new DomainException.NotFound("Pedido de compra"));
    }
}
