package dev.almox.support;

import dev.almox.alerts.domain.OutboxEvent;
import dev.almox.alerts.service.AlertPublisher;
import dev.almox.catalog.domain.Product;
import dev.almox.catalog.domain.Unit;
import dev.almox.catalog.service.ProductService;
import dev.almox.common.MutableClock;
import dev.almox.stock.service.StockService;
import dev.almox.warehouse.domain.Warehouse;
import dev.almox.warehouse.service.WarehouseService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Base dos testes de integração: PostgreSQL de verdade (embutido, sem Docker), banco limpo a cada teste e
 * relógio fixo. Nada de H2: restrições, SKIP LOCKED, FOR UPDATE e o gatilho do livro só existem no Postgres.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(IntegrationTest.Recording.class)
public abstract class IntegrationTest {
    public static final Instant NOW = Instant.parse("2026-11-25T15:00:00Z");
    public static final LocalDate TODAY = LocalDate.of(2026, 11, 25);

    private static final EmbeddedPostgres PG = start();

    private static EmbeddedPostgres start() {
        try {
            return EmbeddedPostgres.builder().start();
        } catch (IOException e) {
            throw new IllegalStateException("não foi possível iniciar o PostgreSQL embutido", e);
        }
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> PG.getJdbcUrl("postgres", "postgres"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
    }

    /** Guarda os alertas publicados para os testes conferirem. */
    @TestConfiguration
    public static class Recording {
        @Bean @Primary
        public RecordingPublisher recordingPublisher() { return new RecordingPublisher(); }
    }

    public static class RecordingPublisher implements AlertPublisher {
        public final List<OutboxEvent> events = new CopyOnWriteArrayList<>();
        public volatile boolean failing;

        @Override
        public void publish(OutboxEvent event) {
            if (failing) throw new IllegalStateException("destino fora do ar");
            events.add(event);
        }
    }

    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected MutableClock clock;
    @Autowired protected ProductService products;
    @Autowired protected WarehouseService warehouses;
    @Autowired protected StockService stock;
    @Autowired protected RecordingPublisher alerts;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("alter table stock_movements disable trigger user");
        jdbc.execute("""
                truncate idempotency_keys, outbox_events, reservation_allocations, reservations, purchase_order_lines,
                         purchase_orders, stock_movements, stock_balances, lots, warehouses, products, users
                restart identity cascade
                """);
        jdbc.execute("alter table stock_movements enable trigger user");
        jdbc.execute("alter sequence po_number_seq restart with 1");
        alerts.events.clear();
        alerts.failing = false;
        clock.set(NOW);
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    // ---- atalhos de cenário --------------------------------------------------------

    protected Warehouse warehouse(String code) {
        return warehouses.create(code, "Depósito " + code);
    }

    protected Product product(String sku, int reorderPoint, int reorderQty, boolean lots) {
        return products.create(new ProductService.Draft(sku, "Produto " + sku, "Geral", Unit.UN, 1000,
                BigDecimal.valueOf(reorderPoint), BigDecimal.valueOf(reorderQty), lots));
    }

    protected Product product(String sku) {
        return product(sku, 0, 0, false);
    }

    protected void receive(Product p, Warehouse w, double qty) {
        stock.receive(new StockService.Receipt(p.getId(), w.getId(), BigDecimal.valueOf(qty), null, null, "teste", null, "teste"));
    }

    protected void receiveLot(Product p, Warehouse w, double qty, String lot, LocalDate expires) {
        stock.receive(new StockService.Receipt(p.getId(), w.getId(), BigDecimal.valueOf(qty), lot, expires, "teste", null, "teste"));
    }

    protected BigDecimal onHand(Product p) {
        return jdbc.queryForObject("select coalesce(sum(on_hand),0) from stock_balances where product_id = ?", BigDecimal.class, p.getId());
    }

    protected BigDecimal available(Product p) {
        return jdbc.queryForObject("select coalesce(sum(on_hand - reserved),0) from stock_balances where product_id = ?", BigDecimal.class, p.getId());
    }

    protected static BigDecimal bd(double v) { return BigDecimal.valueOf(v); }

    protected static boolean same(BigDecimal a, double b) { return a.compareTo(BigDecimal.valueOf(b)) == 0; }
}
