package dev.almox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.almox.catalog.domain.Product;
import dev.almox.common.DomainException;
import dev.almox.reservation.domain.Reservation;
import dev.almox.reservation.domain.ReservationStatus;
import dev.almox.reservation.service.ReservationExpirer;
import dev.almox.reservation.service.ReservationService;
import dev.almox.stock.service.ReconciliationService;
import dev.almox.stock.service.StockService;
import dev.almox.support.IntegrationTest;
import dev.almox.warehouse.domain.Warehouse;
import java.math.BigDecimal;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ReservationTest extends IntegrationTest {
    @Autowired ReservationService reservations;
    @Autowired ReservationExpirer expirer;
    @Autowired ReconciliationService reconciliation;

    private Reservation reserve(String ref, Product p, Warehouse w, double qty, Duration ttl) {
        return reservations.reserve(ref, p.getId(), w.getId(), bd(qty), ttl, "t");
    }

    @Test
    void reservingSetsStockAsideWithoutLeavingTheWarehouse() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1");
        receive(p, cd, 10);
        reserve("PED-1", p, cd, 4, Duration.ofHours(1));
        assertThat(onHand(p)).isEqualByComparingTo("10");
        assertThat(available(p)).isEqualByComparingTo("6");
        // quem não reservou não pode levar o que está separado
        assertThatThrownBy(() -> stock.issue(new StockService.Issue(p.getId(), cd.getId(), bd(7), null, null, "t")))
                .isInstanceOf(DomainException.InsufficientStock.class);
        stock.issue(new StockService.Issue(p.getId(), cd.getId(), bd(6), null, null, "t"));
        assertThat(onHand(p)).isEqualByComparingTo("4");
    }

    @Test
    void fulfillingIssuesExactlyWhatWasReservedFromTheReservedLots() {
        Warehouse cd = warehouse("CD");
        Product p = product("LEITE", 0, 0, true);
        receiveLot(p, cd, 3, "CEDO", TODAY.plusDays(5));
        receiveLot(p, cd, 10, "TARDE", TODAY.plusDays(50));
        Reservation r = reserve("PED-7", p, cd, 5, Duration.ofHours(1));   // 3 do lote CEDO + 2 do TARDE
        assertThat(r.getAllocations()).hasSize(2);
        reservations.fulfill(r.getId(), "t");
        assertThat(onHand(p)).isEqualByComparingTo("8");
        assertThat(jdbc.queryForObject("select count(*) from stock_movements where type = 'ISSUE' and reference = 'PED-7'", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select coalesce(sum(reserved),0) from stock_balances", BigDecimal.class)).isEqualByComparingTo("0");
        assertThat(reservations.get(r.getId()).getStatus()).isEqualTo(ReservationStatus.FULFILLED);
        assertThat(reconciliation.check()).isEmpty();
        assertThatThrownBy(() -> reservations.fulfill(r.getId(), "t")).isInstanceOf(DomainException.Conflict.class);
    }

    @Test
    void cancellingReleasesTheStockAndAllowsReservingAgain() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1");
        receive(p, cd, 10);
        Reservation r = reserve("PED-1", p, cd, 10, Duration.ofHours(1));
        assertThat(available(p)).isEqualByComparingTo("0");
        assertThatThrownBy(() -> reserve("PED-1", p, cd, 1, Duration.ofHours(1))).isInstanceOf(DomainException.class);
        reservations.cancel(r.getId());
        assertThat(available(p)).isEqualByComparingTo("10");
        reserve("PED-1", p, cd, 3, Duration.ofHours(1));   // depois de cancelada, o pedido pode reservar de novo
        assertThat(available(p)).isEqualByComparingTo("7");
    }

    @Test
    void reservationsPastTheirDeadlineReleaseTheStockByThemselves() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1");
        receive(p, cd, 10);
        Reservation r = reserve("PED-1", p, cd, 6, Duration.ofMinutes(30));
        Reservation other = reserve("PED-2", p, cd, 2, Duration.ofHours(5));
        assertThat(expirer.expireDue()).isZero();
        clock.advance(Duration.ofMinutes(31));
        assertThat(expirer.expireDue()).isEqualTo(1);
        assertThat(expirer.expireDue()).isZero();   // repetir não faz nada
        assertThat(reservations.get(r.getId()).getStatus()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(reservations.get(other.getId()).getStatus()).isEqualTo(ReservationStatus.ACTIVE);
        assertThat(available(p)).isEqualByComparingTo("8");
    }

    @Test
    void anExpiredReservationCannotBeFulfilledAfterwards() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1");
        receive(p, cd, 5);
        Reservation r = reserve("PED-1", p, cd, 5, Duration.ofMinutes(10));
        clock.advance(Duration.ofMinutes(11));
        expirer.expireDue();
        assertThatThrownBy(() -> reservations.fulfill(r.getId(), "t")).isInstanceOf(DomainException.Conflict.class);
    }

    @Test
    void validityMustBeBetweenOneMinuteAndSevenDays() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1");
        receive(p, cd, 5);
        assertThatThrownBy(() -> reserve("X", p, cd, 1, Duration.ZERO)).isInstanceOf(DomainException.BusinessRule.class);
        assertThatThrownBy(() -> reserve("X", p, cd, 1, Duration.ofDays(8))).isInstanceOf(DomainException.BusinessRule.class);
    }

    @Test
    void inventoryCountCannotGoBelowWhatIsReserved() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1");
        receive(p, cd, 10);
        reserve("PED-1", p, cd, 8, Duration.ofHours(1));
        assertThatThrownBy(() -> stock.adjust(new StockService.Count(p.getId(), cd.getId(), null, bd(5), "contagem", "t")))
                .isInstanceOf(DomainException.BusinessRule.class).hasMessageContaining("reservado");
    }
}
