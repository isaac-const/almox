package dev.almox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.almox.catalog.domain.Product;
import dev.almox.purchasing.domain.PurchaseOrder;
import dev.almox.purchasing.service.PurchaseOrderService;
import dev.almox.reservation.service.ReservationService;
import dev.almox.support.IntegrationTest;
import dev.almox.warehouse.domain.Warehouse;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** As telas renderizam com dados reais, e as ações de formulário passam pelas mesmas regras de negócio. */
class UiTest extends IntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ReservationService reservations;
    @Autowired PurchaseOrderService orders;

    private Product leite;
    private Warehouse cd;

    private void scenario() {
        cd = warehouse("CD-TERESINA");
        warehouse("LOJA-TIMON");
        leite = product("LAT-001", 10, 30, true);
        Product arroz = product("MER-001", 20, 50, false);
        receiveLot(leite, cd, 12, "L1", TODAY.plusDays(8));
        receiveLot(leite, cd, 30, "L2", TODAY.plusDays(90));
        receive(arroz, cd, 15);
        reservations.reserve("PED-9", arroz.getId(), cd.getId(), bd(3), Duration.ofHours(2), "t");
        PurchaseOrder po = orders.create("Atacadão Norte", "teste", List.of(new PurchaseOrderService.NewLine(arroz.getId(), bd(40), 2000)), "t");
        orders.send(po.getId());
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor admin() {
        return user("ana").roles("ADMIN");
    }

    @Test
    void everyPageRendersForAnAdministrator() throws Exception {
        scenario();
        String[][] pages = {
                {"/", "Painel"}, {"/estoque", "Posição atual por produto"}, {"/estoque?status=baixo", "MER-001"},
                {"/estoque/" + leite.getId(), "Saldos por depósito e lote"}, {"/movimentacoes", "Livro de estoque"},
                {"/reservas", "PED-9"}, {"/compras", "Atacadão Norte"}, {"/compras/1", "Receber agora"}, {"/produtos", "Catálogo"}};
        for (String[] p : pages) {
            String html = mvc.perform(get(p[0]).with(admin())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(html).as(p[0]).contains(p[1]);
        }
    }

    @Test
    void theDashboardShowsTheNumbersFromTheLedger() throws Exception {
        scenario();
        String html = mvc.perform(get("/").with(admin())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("Produtos ativos").contains("Abaixo do mínimo").contains("Lotes vencendo");
        assertThat(html).contains("Precisam de reposição").contains("Produto MER-001");   // arroz: disponível 12 <= 20
    }

    @Test
    void viewerSeesNoWriteControlsAndCannotPost() throws Exception {
        scenario();
        String html = mvc.perform(get("/movimentacoes").with(user("lia").roles("VIEWER"))).andReturn().getResponse().getContentAsString();
        assertThat(html).doesNotContain("Registrar entrada").doesNotContain("Registrar saída");
        mvc.perform(post("/movimentacoes/saida").with(user("lia").roles("VIEWER")).with(csrf())
                .param("productId", "1").param("warehouseId", "1").param("quantity", "1")).andExpect(status().isForbidden());
    }

    @Test
    void postsWithoutCsrfTokenAreRejected() throws Exception {
        scenario();
        mvc.perform(post("/movimentacoes/saida").with(admin())
                .param("productId", leite.getId().toString()).param("warehouseId", cd.getId().toString()).param("quantity", "1"))
                .andExpect(status().isForbidden());
    }

    @Test
    void issueFormRunsTheBusinessRulesAndReportsTheResult() throws Exception {
        scenario();
        mvc.perform(post("/movimentacoes/saida").with(admin()).with(csrf())
                        .param("productId", leite.getId().toString()).param("warehouseId", cd.getId().toString()).param("quantity", "5"))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/movimentacoes")).andExpect(flash().attribute("ok", "Saída registrada."));
        assertThat(onHand(leite)).isEqualByComparingTo("37");
        mvc.perform(post("/movimentacoes/saida").with(admin()).with(csrf())
                        .param("productId", leite.getId().toString()).param("warehouseId", cd.getId().toString()).param("quantity", "999"))
                .andExpect(flash().attribute("error", org.hamcrest.Matchers.containsString("só há")));
        assertThat(onHand(leite)).isEqualByComparingTo("37");   // a recusa não mexeu em nada
    }

    @Test
    void suggestedPurchaseOrderIsBuiltFromTheItemsBelowTheMinimum() throws Exception {
        scenario();
        mvc.perform(post("/compras/sugerir").with(admin()).with(csrf()).param("supplier", "Atacado X"))
                .andExpect(status().is3xxRedirection()).andExpect(flash().attribute("ok", org.hamcrest.Matchers.containsString("itens abaixo do ponto")));
        assertThat(jdbc.queryForObject("select count(*) from purchase_orders where supplier = 'Atacado X'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from purchase_order_lines l join purchase_orders o on o.id = l.purchase_order_id where o.supplier = 'Atacado X'", Integer.class))
                .isEqualTo(1);   // só o arroz está no ponto de reposição
    }

    @Test
    void loginPageIsPublicAndOtherPagesRedirectToIt() throws Exception {
        mvc.perform(get("/login")).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("Entrar")));
        mvc.perform(get("/estoque")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("http://localhost/login"));
    }

    @Test
    void securityHeadersIncludeAContentSecurityPolicy() throws Exception {
        mvc.perform(get("/login")).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                .string("Content-Security-Policy", org.hamcrest.Matchers.containsString("script-src 'self'")));
    }
}
