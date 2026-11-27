package dev.almox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.almox.catalog.domain.Product;
import dev.almox.common.DomainException;
import dev.almox.stock.domain.MovementType;
import dev.almox.stock.domain.StockMovement;
import dev.almox.stock.service.ReconciliationService;
import dev.almox.stock.service.StockService;
import dev.almox.support.IntegrationTest;
import dev.almox.warehouse.domain.Warehouse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;

class StockServiceTest extends IntegrationTest {
    @Autowired ReconciliationService reconciliation;

    private StockService.Issue issue(Product p, Warehouse w, double qty) {
        return new StockService.Issue(p.getId(), w.getId(), bd(qty), "venda", "PED-1", "teste");
    }

    @Test
    void receiptIncreasesBalanceAndWritesTheLedger() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1");
        receive(p, cd, 10);
        receive(p, cd, 5);
        assertThat(onHand(p)).isEqualByComparingTo("15");
        assertThat(jdbc.queryForObject("select count(*) from stock_movements", Integer.class)).isEqualTo(2);
        assertThat(reconciliation.check()).isEmpty();
    }

    @Test
    void issueCannotTakeMoreThanAvailableAndLeavesNothingBehind() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1");
        receive(p, cd, 10);
        assertThatThrownBy(() -> stock.issue(issue(p, cd, 11)))
                .isInstanceOfSatisfying(DomainException.InsufficientStock.class, e -> {
                    assertThat(e.available()).isEqualByComparingTo("10");
                    assertThat(e.requested()).isEqualByComparingTo("11");
                });
        assertThat(onHand(p)).isEqualByComparingTo("10");
        assertThat(jdbc.queryForObject("select count(*) from stock_movements where type = 'ISSUE'", Integer.class)).isZero();
    }

    @Test
    void issuesLeaveTheLotThatExpiresFirst() {
        Warehouse cd = warehouse("CD");
        Product p = product("LEITE", 0, 0, true);
        receiveLot(p, cd, 10, "TARDE", TODAY.plusDays(90));
        receiveLot(p, cd, 10, "CEDO", TODAY.plusDays(10));
        receiveLot(p, cd, 10, "SEM-VALIDADE", null);
        List<StockMovement> out = stock.issue(issue(p, cd, 25));
        // FEFO: CEDO (10), depois TARDE (10), por último o lote sem validade (5)
        assertThat(out).hasSize(3);
        assertThat(out).extracting(m -> lotCode(m.getLotId())).containsExactly("CEDO", "TARDE", "SEM-VALIDADE");
        assertThat(out).extracting(StockMovement::getQuantity).usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .containsExactly(bd(10), bd(10), bd(5));
        assertThat(reconciliation.check()).isEmpty();
    }

    @Test
    void expiredLotsNeverLeave() {
        Warehouse cd = warehouse("CD");
        Product p = product("IOGURTE", 0, 0, true);
        receiveLot(p, cd, 10, "VELHO", TODAY.plusDays(2));
        receiveLot(p, cd, 4, "NOVO", TODAY.plusDays(40));
        clock.advance(java.time.Duration.ofDays(3));   // o lote VELHO venceu
        assertThat(onHand(p)).isEqualByComparingTo("14");   // ainda está fisicamente lá
        assertThatThrownBy(() -> stock.issue(issue(p, cd, 5)))
                .isInstanceOfSatisfying(DomainException.InsufficientStock.class, e -> assertThat(e.available()).isEqualByComparingTo("4"));
        stock.issue(issue(p, cd, 4));   // só o lote válido sai
        assertThat(jdbc.queryForObject("select sum(on_hand) from stock_balances b join lots l on l.id = b.lot_id where l.code = 'VELHO'", BigDecimal.class))
                .isEqualByComparingTo("10");
    }

    @Test
    void cannotReceiveAnAlreadyExpiredLotOrChangeAnExistingLotExpiry() {
        Warehouse cd = warehouse("CD");
        Product p = product("LEITE", 0, 0, true);
        assertThatThrownBy(() -> receiveLot(p, cd, 1, "L1", TODAY.minusDays(1)))
                .isInstanceOf(DomainException.BusinessRule.class).hasMessageContaining("vencido");
        receiveLot(p, cd, 5, "L2", TODAY.plusDays(30));
        assertThatThrownBy(() -> receiveLot(p, cd, 1, "L2", TODAY.plusDays(31)))
                .isInstanceOf(DomainException.BusinessRule.class).hasMessageContaining("já existe com validade");
        receiveLot(p, cd, 5, "L2", TODAY.plusDays(30));   // mesma validade: soma no mesmo lote
        assertThat(onHand(p)).isEqualByComparingTo("10");
    }

    @Test
    void lotIsMandatoryForLotTrackedProductsAndForbiddenOtherwise() {
        Warehouse cd = warehouse("CD");
        Product tracked = product("LEITE", 0, 0, true);
        Product plain = product("ARROZ");
        assertThatThrownBy(() -> receive(tracked, cd, 1)).isInstanceOf(DomainException.BusinessRule.class).hasMessageContaining("controla lote");
        assertThatThrownBy(() -> receiveLot(plain, cd, 1, "L1", null)).isInstanceOf(DomainException.BusinessRule.class).hasMessageContaining("não controla lote");
    }

    @Test
    void transferKeepsTheLotAndLinksTheTwoMovements() {
        Warehouse cd = warehouse("CD");
        Warehouse loja = warehouse("LOJA");
        Product p = product("LEITE", 0, 0, true);
        receiveLot(p, cd, 10, "L1", TODAY.plusDays(20));
        List<StockMovement> ms = stock.transfer(new StockService.Transfer(p.getId(), cd.getId(), loja.getId(), bd(4), "reposição", "teste"));
        assertThat(ms).extracting(StockMovement::getType).containsExactly(MovementType.TRANSFER_OUT, MovementType.TRANSFER_IN);
        assertThat(ms.get(0).getTransferGroup()).isNotNull().isEqualTo(ms.get(1).getTransferGroup());
        assertThat(ms.get(0).getLotId()).isEqualTo(ms.get(1).getLotId());
        assertThat(jdbc.queryForObject("select on_hand from stock_balances where warehouse_id = ?", BigDecimal.class, loja.getId())).isEqualByComparingTo("4");
        assertThat(onHand(p)).isEqualByComparingTo("10");   // o total não muda
        assertThat(reconciliation.check()).isEmpty();
    }

    @Test
    void transferToTheSameWarehouseOrWithoutStockIsRefused() {
        Warehouse cd = warehouse("CD");
        Warehouse loja = warehouse("LOJA");
        Product p = product("A");
        receive(p, cd, 3);
        assertThatThrownBy(() -> stock.transfer(new StockService.Transfer(p.getId(), cd.getId(), cd.getId(), bd(1), null, "t")))
                .isInstanceOf(DomainException.BusinessRule.class);
        assertThatThrownBy(() -> stock.transfer(new StockService.Transfer(p.getId(), cd.getId(), loja.getId(), bd(9), null, "t")))
                .isInstanceOf(DomainException.InsufficientStock.class);
        assertThat(onHand(p)).isEqualByComparingTo("3");
    }

    @Test
    void adjustmentRecordsOnlyTheDifferenceAndRequiresAReason() {
        Warehouse cd = warehouse("CD");
        Product p = product("A");
        receive(p, cd, 10);
        List<StockMovement> down = stock.adjust(new StockService.Count(p.getId(), cd.getId(), null, bd(7), "contagem", "t"));
        assertThat(down).singleElement().satisfies(m -> {
            assertThat(m.getType()).isEqualTo(MovementType.ADJUSTMENT_OUT);
            assertThat(m.getQuantity()).isEqualByComparingTo("3");
        });
        assertThat(stock.adjust(new StockService.Count(p.getId(), cd.getId(), null, bd(7), "contagem", "t"))).isEmpty();   // sem diferença
        assertThat(stock.adjust(new StockService.Count(p.getId(), cd.getId(), null, bd(9), "achei 2 na prateleira", "t")).get(0).getType())
                .isEqualTo(MovementType.ADJUSTMENT_IN);
        assertThatThrownBy(() -> stock.adjust(new StockService.Count(p.getId(), cd.getId(), null, bd(1), " ", "t")))
                .isInstanceOf(DomainException.BusinessRule.class).hasMessageContaining("motivo");
        assertThat(onHand(p)).isEqualByComparingTo("9");
        assertThat(reconciliation.check()).isEmpty();
    }

    @Test
    void inactiveProductOrWarehouseCannotMove() {
        Warehouse cd = warehouse("CD");
        Product p = product("A");
        assertThatThrownBy(() -> stock.receive(new StockService.Receipt(p.getId(), 999L, bd(1), null, null, null, null, "t")))
                .isInstanceOf(DomainException.NotFound.class);
        products.deactivate(p.getId());
        assertThatThrownBy(() -> receive(p, cd, 1)).isInstanceOf(DomainException.BusinessRule.class).hasMessageContaining("inativo");
    }

    @Test
    void productWithStockCannotBeDeactivated() {
        Warehouse cd = warehouse("CD");
        Product p = product("A");
        receive(p, cd, 2);
        assertThatThrownBy(() -> products.deactivate(p.getId())).isInstanceOf(DomainException.BusinessRule.class).hasMessageContaining("saldo");
    }

    @Test
    void theDatabaseItselfRefusesNegativeBalanceAndLedgerChanges() {
        Warehouse cd = warehouse("CD");
        Product p = product("A");
        receive(p, cd, 5);
        // o saldo nunca fica negativo, mesmo que alguém escreva direto no banco
        assertThatThrownBy(() -> jdbc.update("update stock_balances set on_hand = -1")).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("update stock_balances set reserved = on_hand + 1")).isInstanceOf(DataAccessException.class);
        // o livro é imutável: nem UPDATE nem DELETE
        assertThatThrownBy(() -> jdbc.update("update stock_movements set quantity = 99")).hasMessageContaining("imutável");
        assertThatThrownBy(() -> jdbc.update("delete from stock_movements")).hasMessageContaining("imutável");
    }

    private String lotCode(Long lotId) {
        return jdbc.queryForObject("select code from lots where id = ?", String.class, lotId);
    }

    @SuppressWarnings("unused")
    private LocalDate unused() { return TODAY; }
}
