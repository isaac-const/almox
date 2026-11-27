package dev.almox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.almox.catalog.domain.Product;
import dev.almox.common.DomainException;
import dev.almox.purchasing.domain.PoStatus;
import dev.almox.purchasing.domain.PurchaseOrder;
import dev.almox.purchasing.service.PurchaseOrderService;
import dev.almox.stock.service.ReconciliationService;
import dev.almox.support.IntegrationTest;
import dev.almox.warehouse.domain.Warehouse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class PurchaseOrderTest extends IntegrationTest {
    @Autowired PurchaseOrderService orders;
    @Autowired ReconciliationService reconciliation;

    private PurchaseOrder order(Product p, double qty) {
        return orders.create("Fornecedor X", null, List.of(new PurchaseOrderService.NewLine(p.getId(), bd(qty), 1500)), "t");
    }

    private PurchaseOrderService.ReceiptLine line(PurchaseOrder po, double qty) {
        return new PurchaseOrderService.ReceiptLine(po.getLines().get(0).getId(), bd(qty), null, null);
    }

    @Test
    void numberingStatusAndTotal() {
        Product p = product("A-1");
        PurchaseOrder po = order(p, 10);
        assertThat(po.getNumber()).isEqualTo("PC-2026-00001");
        assertThat(order(p, 1).getNumber()).isEqualTo("PC-2026-00002");
        assertThat(po.getStatus()).isEqualTo(PoStatus.DRAFT);
        assertThat(po.totalCents()).isEqualTo(15000);
    }

    @Test
    void partialThenCompleteReceivingFeedsTheStockAndTheLedger() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1");
        PurchaseOrder po = order(p, 10);
        assertThatThrownBy(() -> orders.receive(po.getId(), cd.getId(), List.of(line(po, 1)), "t"))
                .isInstanceOf(DomainException.BusinessRule.class).hasMessageContaining("Rascunho");
        orders.send(po.getId());
        assertThat(orders.receive(po.getId(), cd.getId(), List.of(line(po, 4)), "t").getStatus()).isEqualTo(PoStatus.PARTIALLY_RECEIVED);
        assertThat(onHand(p)).isEqualByComparingTo("4");
        assertThat(orders.receive(po.getId(), cd.getId(), List.of(line(po, 6)), "t").getStatus()).isEqualTo(PoStatus.RECEIVED);
        assertThat(onHand(p)).isEqualByComparingTo("10");
        assertThat(jdbc.queryForObject("select count(*) from stock_movements where reference = ?", Integer.class, po.getNumber())).isEqualTo(2);
        assertThat(reconciliation.check()).isEmpty();
    }

    @Test
    void receivingMoreThanPendingIsRefusedAndNothingEntersTheStock() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1");
        PurchaseOrder po = order(p, 10);
        orders.send(po.getId());
        assertThatThrownBy(() -> orders.receive(po.getId(), cd.getId(), List.of(line(po, 11)), "t"))
                .isInstanceOf(DomainException.BusinessRule.class).hasMessageContaining("excede");
        assertThat(onHand(p)).isEqualByComparingTo("0");
        assertThat(orders.get(po.getId()).getLines().get(0).getReceivedQty()).isEqualByComparingTo("0");
    }

    @Test
    void aFailureInTheSecondLineRollsBackTheFirst() {
        Warehouse cd = warehouse("CD");
        Product a = product("A-1");
        Product leite = product("LEITE", 0, 0, true);   // exige lote, e a linha não informa
        PurchaseOrder po = orders.create("F", null, List.of(
                new PurchaseOrderService.NewLine(a.getId(), bd(5), 100),
                new PurchaseOrderService.NewLine(leite.getId(), bd(5), 100)), "t");
        orders.send(po.getId());
        var l1 = new PurchaseOrderService.ReceiptLine(po.getLines().get(0).getId(), bd(5), null, null);
        var l2 = new PurchaseOrderService.ReceiptLine(po.getLines().get(1).getId(), bd(5), null, null);
        assertThatThrownBy(() -> orders.receive(po.getId(), cd.getId(), List.of(l1, l2), "t")).isInstanceOf(DomainException.BusinessRule.class);
        assertThat(onHand(a)).isEqualByComparingTo("0");   // tudo ou nada
        assertThat(orders.get(po.getId()).getStatus()).isEqualTo(PoStatus.SENT);
    }

    @Test
    void lotTrackedLineReceivesIntoTheInformedLot() {
        Warehouse cd = warehouse("CD");
        Product leite = product("LEITE", 0, 0, true);
        PurchaseOrder po = order(leite, 6);
        orders.send(po.getId());
        orders.receive(po.getId(), cd.getId(), List.of(new PurchaseOrderService.ReceiptLine(
                po.getLines().get(0).getId(), bd(6), "L-77", LocalDate.of(2027, 1, 10))), "t");
        assertThat(jdbc.queryForObject("select l.expires_on::text from lots l where l.code = 'L-77'", String.class)).isEqualTo("2027-01-10");
    }

    @Test
    void cancellationRules() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1");
        PurchaseOrder draft = order(p, 5);
        assertThat(orders.cancel(draft.getId()).getStatus()).isEqualTo(PoStatus.CANCELLED);
        assertThatThrownBy(() -> orders.send(draft.getId())).isInstanceOf(DomainException.BusinessRule.class);
        PurchaseOrder received = order(p, 5);
        orders.send(received.getId());
        orders.receive(received.getId(), cd.getId(), List.of(line(received, 2)), "t");
        assertThatThrownBy(() -> orders.cancel(received.getId())).isInstanceOf(DomainException.BusinessRule.class);
    }

    @Test
    void emptyOrdersAndDuplicateProductsAreRefused() {
        Product p = product("A-1");
        assertThatThrownBy(() -> orders.create("F", null, List.of(), "t")).isInstanceOf(DomainException.BusinessRule.class);
        assertThatThrownBy(() -> orders.create("F", null, List.of(
                new PurchaseOrderService.NewLine(p.getId(), bd(1), 1), new PurchaseOrderService.NewLine(p.getId(), bd(2), 1)), "t"))
                .isInstanceOf(DomainException.BusinessRule.class).hasMessageContaining("já está neste pedido");
    }

    @Test
    void twoSimultaneousReceiptsOfTheWholeOrderLetOnlyOneThrough() throws Exception {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1");
        PurchaseOrder po = order(p, 10);
        orders.send(po.getId());
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            results.add(pool.submit(() -> {
                go.await();
                try {
                    orders.receive(po.getId(), cd.getId(), List.of(line(po, 10)), "t");
                    return true;
                } catch (DomainException e) {
                    return false;
                }
            }));
        }
        go.countDown();
        int success = 0;
        for (Future<Boolean> f : results) if (f.get(30, TimeUnit.SECONDS)) success++;
        pool.shutdown();
        assertThat(success).isEqualTo(1);
        assertThat(onHand(p)).isEqualByComparingTo(BigDecimal.TEN);   // entrou uma vez só
    }
}
