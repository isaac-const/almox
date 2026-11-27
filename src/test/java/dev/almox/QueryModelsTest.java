package dev.almox;

import static org.assertj.core.api.Assertions.assertThat;

import dev.almox.catalog.domain.Product;
import dev.almox.stock.service.StockQueryService;
import dev.almox.stock.service.StockService;
import dev.almox.support.IntegrationTest;
import dev.almox.warehouse.domain.Warehouse;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Os modelos de leitura (painel e relatórios) devem refletir o livro, sem contar duas vezes o que só mudou de lugar. */
class QueryModelsTest extends IntegrationTest {
    @Autowired StockQueryService query;

    @Test
    void transfersAreNotCountedAsInflowOrOutflow() {
        Warehouse cd = warehouse("CD");
        Warehouse loja = warehouse("LOJA");
        Product p = product("A-1");
        receive(p, cd, 100);
        stock.transfer(new StockService.Transfer(p.getId(), cd.getId(), loja.getId(), bd(40), null, "t"));
        stock.issue(new StockService.Issue(p.getId(), loja.getId(), bd(10), null, null, "t"));
        var today = query.flowPerDay(3).get(2);
        assertThat(today.in()).isEqualByComparingTo("100");
        assertThat(today.out()).isEqualByComparingTo("10");
        assertThat(today.movements()).isEqualTo(4);   // o livro tem tudo; o fluxo só tem o que entrou ou saiu da empresa
    }

    @Test
    void flowIncludesDaysWithoutMovementAsZero() {
        var flow = query.flowPerDay(14);
        assertThat(flow).hasSize(14);
        assertThat(flow).allSatisfy(d -> assertThat(d.movements()).isZero());
        assertThat(flow.get(13).day()).isEqualTo(TODAY);
    }

    @Test
    void overviewSumsWarehousesOrFiltersOne() {
        Warehouse cd = warehouse("CD");
        Warehouse loja = warehouse("LOJA");
        Product p = product("A-1");
        receive(p, cd, 30);
        receive(p, loja, 5);
        assertThat(query.overview("", null, "")).singleElement().satisfies(r -> assertThat(r.onHand()).isEqualByComparingTo("35"));
        assertThat(query.overview("", loja.getId(), "")).singleElement().satisfies(r -> assertThat(r.onHand()).isEqualByComparingTo("5"));
        assertThat(query.overview("zzz", null, "")).isEmpty();
        assertThat(query.overview("a-1", null, "Geral")).hasSize(1);   // busca sem diferenciar caixa
    }

    @Test
    void statusAndLowStockReportFollowAvailableNotOnHand() {
        Warehouse cd = warehouse("CD");
        Product low = product("BAIXO", 10, 40, false);
        Product out = product("ZERADO", 5, 20, false);
        Product ok = product("OK", 5, 20, false);
        receive(low, cd, 12);
        receive(ok, cd, 50);
        stock.issue(new StockService.Issue(low.getId(), cd.getId(), bd(2), null, null, "t"));   // 10 = no ponto
        var byStatus = query.overview("", null, "");
        assertThat(byStatus).filteredOn(r -> r.sku().equals("BAIXO")).singleElement().satisfies(r -> assertThat(r.status()).isEqualTo(StockQueryService.Status.LOW));
        assertThat(byStatus).filteredOn(r -> r.sku().equals("ZERADO")).singleElement().satisfies(r -> assertThat(r.status()).isEqualTo(StockQueryService.Status.OUT));
        assertThat(byStatus).filteredOn(r -> r.sku().equals("OK")).singleElement().satisfies(r -> assertThat(r.status()).isEqualTo(StockQueryService.Status.OK));
        assertThat(query.lowStock()).extracting(StockQueryService.LowStockItem::sku).containsExactly("ZERADO", "BAIXO");   // o mais crítico primeiro
        assertThat(query.lowStock().get(1).suggestedQuantity()).isEqualByComparingTo("40");
        assertThat(out.getId()).isNotNull();
    }

    @Test
    void expiringReportFlagsExpiredLotsAndOrdersByDate() {
        Warehouse cd = warehouse("CD");
        Product p = product("LEITE", 0, 0, true);
        receiveLot(p, cd, 5, "VENCE-LOGO", TODAY.plusDays(3));
        receiveLot(p, cd, 5, "VENCE-AMANHA", TODAY.plusDays(1));
        receiveLot(p, cd, 5, "LONGE", TODAY.plusDays(200));
        assertThat(query.expiring(30)).extracting(StockQueryService.ExpiringLot::lotCode).containsExactly("VENCE-AMANHA", "VENCE-LOGO");
        clock.advance(Duration.ofDays(2));
        var after = query.expiring(30);
        assertThat(after.get(0).lotCode()).isEqualTo("VENCE-AMANHA");
        assertThat(after.get(0).expired()).isTrue();
        assertThat(after.get(1).expired()).isFalse();
    }

    @Test
    void valuationMultipliesBalanceByUnitCost() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1");   // custo 1000 centavos
        receive(p, cd, 3);
        assertThat(query.valuation().totalCents()).isEqualTo(3000);
        assertThat(query.valuation().byCategory()).singleElement().satisfies(c -> assertThat(c.category()).isEqualTo("Geral"));
        assertThat(query.kpis().totalValueCents()).isEqualTo(3000);
    }

    @Test
    void ledgerShowsNamesAndDirection() {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1");
        receive(p, cd, 4);
        stock.issue(new StockService.Issue(p.getId(), cd.getId(), bd(1), "venda", "PED-1", "ana"));
        var rows = query.ledger(null, null, 10);
        assertThat(rows).extracting(StockQueryService.LedgerRow::type).containsExactly("ISSUE", "RECEIPT");
        assertThat(rows.get(0)).satisfies(r -> {
            assertThat(r.sku()).isEqualTo("A-1");
            assertThat(r.warehouse()).isEqualTo("CD");
            assertThat(r.incoming()).isFalse();
            assertThat(r.reference()).isEqualTo("PED-1");
            assertThat(r.user()).isEqualTo("ana");
        });
        assertThat(query.ledger(null, "RECEIPT", 10)).hasSize(1);
        assertThat(query.ledger(p.getId() + 99, null, 10)).isEmpty();
    }
}
