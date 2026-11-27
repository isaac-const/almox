package dev.almox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.almox.security.AppUser;
import dev.almox.security.UserRepository;
import dev.almox.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class ApiTest extends IntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder encoder;

    @BeforeEach
    void seedUsers() {
        users.save(new AppUser("ana", encoder.encode("senha-ana-123"), "Ana Admin", AppUser.Role.ADMIN));
        users.save(new AppUser("beto", encoder.encode("senha-beto-123"), "Beto Operador", AppUser.Role.OPERATOR));
        users.save(new AppUser("lia", encoder.encode("senha-lia-123"), "Lia Leitora", AppUser.Role.VIEWER));
    }

    private String token(String user, String password) throws Exception {
        MvcResult r = mvc.perform(post("/api/v1/auth/token").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(user, password))).andExpect(status().isOk()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String admin() throws Exception { return token("ana", "senha-ana-123"); }
    private String operator() throws Exception { return token("beto", "senha-beto-123"); }
    private String viewer() throws Exception { return token("lia", "senha-lia-123"); }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder b, String token) {
        return b.header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON);
    }

    private long create(String url, String token, String body) throws Exception {
        MvcResult r = mvc.perform(as(post(url), token).content(body)).andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("id").asLong();
    }

    private long warehouseId(String t, String code) throws Exception {
        return create("/api/v1/warehouses", t, "{\"code\":\"%s\",\"name\":\"Depósito %s\"}".formatted(code, code));
    }

    private long productId(String t, String sku) throws Exception {
        return create("/api/v1/products", t, ("{\"sku\":\"%s\",\"name\":\"Produto %s\",\"category\":\"Geral\",\"unit\":\"UN\","
                + "\"unitCostCents\":500,\"reorderPoint\":5,\"reorderQuantity\":20,\"tracksLots\":false}").formatted(sku, sku));
    }

    // ---- autenticação e perfis ---------------------------------------------------------

    @Test
    void requestsWithoutTokenAreRejectedWithProblemJson() throws Exception {
        mvc.perform(get("/api/v1/products")).andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Não autenticado"));
        mvc.perform(get("/api/v1/products").header("Authorization", "Bearer lixo")).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordAndUnknownUserGetTheSameAnswer() throws Exception {
        for (String body : new String[] {"{\"username\":\"ana\",\"password\":\"errada\"}", "{\"username\":\"fantasma\",\"password\":\"x\"}"}) {
            mvc.perform(post("/api/v1/auth/token").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.detail").value("Usuário ou senha incorretos"));
        }
    }

    @Test
    void rolesDecideWhoCanWrite() throws Exception {
        String body = "{\"code\":\"CD\",\"name\":\"Centro\"}";
        // leitura: lê, mas não escreve
        mvc.perform(as(get("/api/v1/warehouses"), viewer())).andExpect(status().isOk());
        mvc.perform(as(post("/api/v1/movements/receipts"), viewer()).content("{}")).andExpect(status().isForbidden());
        // operador movimenta, mas não cadastra depósito nem produto
        mvc.perform(as(post("/api/v1/warehouses"), operator()).content(body)).andExpect(status().isForbidden());
        mvc.perform(as(post("/api/v1/products"), operator()).content("{}")).andExpect(status().isForbidden());
        // administrador faz tudo
        mvc.perform(as(post("/api/v1/warehouses"), admin()).content(body)).andExpect(status().isCreated());
        mvc.perform(as(get("/api/v1/stock/reconciliation"), admin())).andExpect(status().isOk()).andExpect(content().json("[]"));
        mvc.perform(as(get("/api/v1/stock/reconciliation"), operator())).andExpect(status().isForbidden());
    }

    @Test
    void validationErrorsListTheInvalidFields() throws Exception {
        mvc.perform(as(post("/api/v1/products"), admin()).content("{\"sku\":\"\",\"name\":\"x\",\"category\":\"c\",\"unit\":\"UN\",\"unitCostCents\":-1,"
                        + "\"reorderPoint\":0,\"reorderQuantity\":0}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.title").value("Requisição inválida"))
                .andExpect(jsonPath("$.fields.sku").exists()).andExpect(jsonPath("$.fields.unitCostCents").exists());
    }

    // ---- fluxo completo e erros de negócio ---------------------------------------------

    @Test
    void fullFlowFromCatalogToLedger() throws Exception {
        String a = admin(), o = operator();
        long w = warehouseId(a, "CD");
        long p = productId(a, "ARROZ-5KG");
        mvc.perform(as(post("/api/v1/products"), a).content("{\"sku\":\"arroz-5kg\",\"name\":\"x\",\"category\":\"c\",\"unit\":\"UN\",\"unitCostCents\":1,"
                        + "\"reorderPoint\":0,\"reorderQuantity\":0,\"tracksLots\":false}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Conflito"));   // SKU repetido (sem diferenciar caixa)

        mvc.perform(as(post("/api/v1/movements/receipts"), o).content("{\"productId\":%d,\"warehouseId\":%d,\"quantity\":12,\"reference\":\"NF-9\"}".formatted(p, w)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.movements[0].type").value("RECEIPT"))
                .andExpect(jsonPath("$.movements[0].createdBy").value("beto"));
        mvc.perform(as(post("/api/v1/movements/issues"), o).content("{\"productId\":%d,\"warehouseId\":%d,\"quantity\":9,\"reason\":\"venda\"}".formatted(p, w)))
                .andExpect(status().isCreated());

        mvc.perform(as(get("/api/v1/stock"), o)).andExpect(jsonPath("$[0].sku").value("ARROZ-5KG"))
                .andExpect(jsonPath("$[0].onHand").value(3)).andExpect(jsonPath("$[0].status").doesNotExist());
        mvc.perform(as(get("/api/v1/reports/low-stock"), o)).andExpect(jsonPath("$[0].sku").value("ARROZ-5KG"))
                .andExpect(jsonPath("$[0].suggestedQuantity").value(20));
        mvc.perform(as(get("/api/v1/movements?productId=" + p), o)).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].type").value("ISSUE"));   // mais recentes primeiro
        mvc.perform(as(get("/api/v1/reports/valuation"), o)).andExpect(jsonPath("$.totalCents").value(1500));
    }

    @Test
    void insufficientStockIsAConflictThatSaysHowMuchThereIs() throws Exception {
        String a = admin();
        long w = warehouseId(a, "CD");
        long p = productId(a, "A-1");
        mvc.perform(as(post("/api/v1/movements/receipts"), a).content("{\"productId\":%d,\"warehouseId\":%d,\"quantity\":3}".formatted(p, w))).andExpect(status().isCreated());
        mvc.perform(as(post("/api/v1/movements/issues"), a).content("{\"productId\":%d,\"warehouseId\":%d,\"quantity\":8}".formatted(p, w)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Estoque insuficiente"))
                .andExpect(jsonPath("$.available").value(3)).andExpect(jsonPath("$.requested").value(8));
    }

    // ---- idempotência ------------------------------------------------------------------

    @Test
    void repeatingARequestWithTheSameKeyDoesNotRepeatTheEffect() throws Exception {
        String a = admin();
        long w = warehouseId(a, "CD");
        long p = productId(a, "A-1");
        String body = "{\"productId\":%d,\"warehouseId\":%d,\"quantity\":10}".formatted(p, w);
        MvcResult first = mvc.perform(as(post("/api/v1/movements/receipts"), a).header("Idempotency-Key", "k-1").content(body))
                .andExpect(status().isCreated()).andReturn();
        MvcResult retry = mvc.perform(as(post("/api/v1/movements/receipts"), a).header("Idempotency-Key", "k-1").content(body))
                .andExpect(status().isCreated()).andReturn();
        JsonNode a1 = json.readTree(first.getResponse().getContentAsString()), a2 = json.readTree(retry.getResponse().getContentAsString());
        assertThat(a2).isEqualTo(a1);   // mesma resposta, mesmo id de movimento
        assertThat(onHandOf(p)).isEqualByComparingTo("10");
        assertThat(jdbc.queryForObject("select count(*) from stock_movements", Integer.class)).isEqualTo(1);
    }

    @Test
    void theSameKeyWithADifferentBodyIsRefused() throws Exception {
        String a = admin();
        long w = warehouseId(a, "CD");
        long p = productId(a, "A-1");
        mvc.perform(as(post("/api/v1/movements/receipts"), a).header("Idempotency-Key", "k-2")
                .content("{\"productId\":%d,\"warehouseId\":%d,\"quantity\":10}".formatted(p, w))).andExpect(status().isCreated());
        mvc.perform(as(post("/api/v1/movements/receipts"), a).header("Idempotency-Key", "k-2")
                        .content("{\"productId\":%d,\"warehouseId\":%d,\"quantity\":99}".formatted(p, w)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("requisição diferente")));
        assertThat(onHandOf(p)).isEqualByComparingTo("10");
    }

    @Test
    void aFailedOperationDoesNotConsumeItsKey() throws Exception {
        String a = admin();
        long w = warehouseId(a, "CD");
        long p = productId(a, "A-1");
        String issue = "{\"productId\":%d,\"warehouseId\":%d,\"quantity\":5}".formatted(p, w);
        mvc.perform(as(post("/api/v1/movements/issues"), a).header("Idempotency-Key", "k-3").content(issue)).andExpect(status().isConflict());
        mvc.perform(as(post("/api/v1/movements/receipts"), a).content("{\"productId\":%d,\"warehouseId\":%d,\"quantity\":9}".formatted(p, w))).andExpect(status().isCreated());
        mvc.perform(as(post("/api/v1/movements/issues"), a).header("Idempotency-Key", "k-3").content(issue)).andExpect(status().isCreated());   // agora há saldo
    }

    // ---- documentação e operação -------------------------------------------------------

    @Test
    void openApiAndHealthAreAvailable() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andExpect(jsonPath("$.paths['/api/v1/movements/issues']").exists())
                .andExpect(jsonPath("$.info.title").value("Almox API"));
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isFound());   // métricas exigem login
    }

    @Test
    void unknownResourcesAre404ProblemJson() throws Exception {
        mvc.perform(as(get("/api/v1/products/999999"), admin())).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Não encontrado")).andExpect(jsonPath("$.detail").value("Produto não encontrado(a)"));
    }

    private java.math.BigDecimal onHandOf(long productId) {
        return jdbc.queryForObject("select coalesce(sum(on_hand),0) from stock_balances where product_id = ?", java.math.BigDecimal.class, productId);
    }
}
