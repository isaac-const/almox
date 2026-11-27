package dev.almox;

import static org.assertj.core.api.Assertions.assertThat;

import dev.almox.alerts.service.OutboxDispatcher;
import dev.almox.catalog.domain.Product;
import dev.almox.reservation.service.ReservationService;
import dev.almox.stock.service.StockService;
import dev.almox.support.IntegrationTest;
import dev.almox.warehouse.domain.Warehouse;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class OutboxAlertTest extends IntegrationTest {
    @Autowired OutboxDispatcher dispatcher;
    @Autowired ReservationService reservations;

    private void issue(Product p, Warehouse w, double qty) {
        stock.issue(new StockService.Issue(p.getId(), w.getId(), bd(qty), null, null, "t"));
    }

    private int pending() {
        return jdbc.queryForObject("select count(*) from outbox_events where published_at is null", Integer.class);
    }

    @Test
    void crossingTheReorderPointRaisesExactlyOneAlert() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1", 10, 40, false);
        receive(p, cd, 15);
        assertThat(pending()).isZero();
        issue(p, cd, 4);   // 11: ainda acima
        assertThat(pending()).isZero();
        issue(p, cd, 1);   // 10: chegou no ponto
        assertThat(pending()).isEqualTo(1);
        issue(p, cd, 3);   // continua abaixo: não repete
        issue(p, cd, 2);
        assertThat(pending()).isEqualTo(1);
        assertThat(dispatcher.dispatchBatch()).isEqualTo(1);
        assertThat(alerts.events).singleElement().satisfies(e -> {
            assertThat(e.getType()).isEqualTo("LOW_STOCK");
            assertThat(e.getAggregateId()).isEqualTo(p.getId());
            assertThat(e.getPayload()).contains("\"sku\":\"A-1\"").contains("\"suggestedOrderQuantity\":40");
        });
        assertThat(dispatcher.dispatchBatch()).isZero();   // já publicado
    }

    @Test
    void afterReplenishingTheNextDropAlertsAgain() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1", 10, 40, false);
        receive(p, cd, 12);
        issue(p, cd, 5);
        dispatcher.dispatchBatch();
        receive(p, cd, 30);   // 37: repôs acima do ponto, rearma o alerta
        issue(p, cd, 30);     // 7: cruza de novo
        assertThat(dispatcher.dispatchBatch()).isEqualTo(1);
        assertThat(alerts.events).hasSize(2);
    }

    @Test
    void reservedStockCountsAsUnavailableForTheAlert() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1", 10, 40, false);
        receive(p, cd, 20);
        reservations.reserve("PED-1", p.getId(), cd.getId(), bd(12), Duration.ofHours(1), "t");   // disponível: 8
        assertThat(pending()).isEqualTo(1);
    }

    @Test
    void aFailingDestinationKeepsTheEventForANewAttempt() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1", 10, 40, false);
        receive(p, cd, 11);
        issue(p, cd, 5);
        alerts.failing = true;
        assertThat(dispatcher.dispatchBatch()).isZero();
        assertThat(jdbc.queryForObject("select attempts from outbox_events", Integer.class)).isEqualTo(1);
        assertThat(pending()).isEqualTo(1);
        alerts.failing = false;
        assertThat(dispatcher.dispatchBatch()).isEqualTo(1);
        assertThat(pending()).isZero();
    }

    @Test
    void noEventIsStoredWhenTheStockChangeFails() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1", 10, 40, false);
        receive(p, cd, 11);
        try {
            issue(p, cd, 50);
        } catch (RuntimeException expected) {
            // saldo insuficiente: a transação inteira é desfeita
        }
        assertThat(jdbc.queryForObject("select count(*) from outbox_events", Integer.class)).isZero();
    }
}
