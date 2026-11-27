package dev.almox.config;

import dev.almox.catalog.domain.Product;
import dev.almox.catalog.domain.Unit;
import dev.almox.catalog.service.ProductService;
import dev.almox.common.MutableClock;
import dev.almox.purchasing.domain.PurchaseOrder;
import dev.almox.purchasing.service.PurchaseOrderService;
import dev.almox.reservation.service.ReservationService;
import dev.almox.security.AppUser;
import dev.almox.security.UserRepository;
import dev.almox.stock.service.StockService;
import dev.almox.warehouse.domain.Warehouse;
import dev.almox.warehouse.service.WarehouseService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Dados de demonstração (distribuidora fictícia de Teresina, 20 dias de histórico).
 * Tudo passa pelos serviços reais, então o livro, os saldos e os alertas nascem com as mesmas regras de produção.
 * Só roda com almox.demo.enabled=true e se o banco estiver vazio.
 */
@Component
@ConditionalOnProperty(name = "almox.demo.enabled", havingValue = "true")
public class DemoDataLoader implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DemoDataLoader.class);

    private record Item(String sku, String name, String category, Unit unit, long costCents, int reorderPoint,
                        int reorderQty, boolean lots, int finalCd, int finalLoja) {}

    private static final List<Item> ITEMS = List.of(
            new Item("MER-001", "Arroz branco tipo 1 5kg", "Mercearia", Unit.UN, 2290, 60, 120, false, 180, 40),
            new Item("MER-002", "Feijão carioca 1kg", "Mercearia", Unit.UN, 840, 80, 160, false, 35, 12),
            new Item("MER-003", "Açúcar refinado 1kg", "Mercearia", Unit.UN, 410, 70, 140, false, 210, 55),
            new Item("MER-004", "Óleo de soja 900ml", "Mercearia", Unit.UN, 620, 90, 180, false, 0, 0),
            new Item("MER-005", "Macarrão espaguete 500g", "Mercearia", Unit.UN, 330, 60, 120, false, 150, 35),
            new Item("MER-006", "Farinha de mandioca 1kg", "Mercearia", Unit.UN, 520, 40, 80, false, 22, 8),
            new Item("LAT-001", "Leite integral 1L (caixa c/12)", "Laticínios", Unit.CX, 5400, 25, 50, true, 70, 18),
            new Item("LAT-002", "Iogurte natural 170g", "Laticínios", Unit.UN, 180, 100, 200, true, 160, 60),
            new Item("LAT-003", "Queijo mussarela fatiado", "Laticínios", Unit.KG, 3890, 15, 30, true, 24, 6),
            new Item("BEB-001", "Refrigerante cola 2L", "Bebidas", Unit.UN, 590, 120, 240, false, 260, 90),
            new Item("BEB-002", "Suco de caju 1L", "Bebidas", Unit.UN, 480, 50, 100, true, 44, 14),
            new Item("BEB-003", "Água mineral 1,5L (fardo c/6)", "Bebidas", Unit.CX, 1450, 40, 80, false, 18, 7),
            new Item("LIM-001", "Detergente neutro 500ml", "Limpeza", Unit.UN, 210, 150, 300, false, 410, 120),
            new Item("LIM-002", "Água sanitária 2L", "Limpeza", Unit.UN, 390, 80, 160, false, 95, 30),
            new Item("LIM-003", "Desinfetante floral 2L", "Limpeza", Unit.UN, 560, 60, 120, false, 60, 25),
            new Item("LIM-004", "Sabão em pó 1kg", "Limpeza", Unit.UN, 1090, 50, 100, false, 28, 9),
            new Item("HIG-001", "Papel higiênico folha dupla (pacote c/12)", "Higiene", Unit.CX, 1890, 45, 90, false, 120, 38),
            new Item("HIG-002", "Sabonete 85g", "Higiene", Unit.UN, 140, 200, 400, false, 520, 160),
            new Item("HIG-003", "Creme dental 90g", "Higiene", Unit.UN, 260, 120, 240, false, 130, 40),
            new Item("PAP-001", "Caderno universitário 96 folhas", "Papelaria", Unit.UN, 1190, 40, 80, false, 75, 20),
            new Item("PAP-002", "Caneta esferográfica azul (caixa c/50)", "Papelaria", Unit.CX, 3290, 12, 24, false, 30, 8),
            new Item("PAP-003", "Papel A4 75g (resma 500 folhas)", "Papelaria", Unit.UN, 2390, 50, 100, false, 140, 30));

    private final ProductService products;
    private final WarehouseService warehouses;
    private final StockService stock;
    private final ReservationService reservations;
    private final PurchaseOrderService purchasing;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final MutableClock clock;
    private final String password;

    public DemoDataLoader(ProductService products, WarehouseService warehouses, StockService stock,
                          ReservationService reservations, PurchaseOrderService purchasing, UserRepository users,
                          PasswordEncoder encoder, MutableClock clock,
                          @Value("${almox.demo.password:almox-demo-2026}") String password) {
        this.products = products;
        this.warehouses = warehouses;
        this.stock = stock;
        this.reservations = reservations;
        this.purchasing = purchasing;
        this.users = users;
        this.encoder = encoder;
        this.clock = clock;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (users.count() > 0) {
            log.info("demo: o banco já tem dados, nada a fazer");
            return;
        }
        users.save(new AppUser("admin", encoder.encode(password), "Marcos Teles", AppUser.Role.ADMIN));
        users.save(new AppUser("operador", encoder.encode(password), "Luana Barros", AppUser.Role.OPERATOR));
        users.save(new AppUser("leitura", encoder.encode(password), "Carlos Nunes", AppUser.Role.VIEWER));

        Warehouse cd = warehouses.create("CD-TERESINA", "Centro de Distribuição Teresina");
        Warehouse loja = warehouses.create("LOJA-TIMON", "Loja Timon");
        List<Product> created = new ArrayList<>();
        for (Item i : ITEMS) {
            created.add(products.create(new ProductService.Draft(i.sku(), i.name(), i.category(), i.unit(), i.costCents(),
                    BigDecimal.valueOf(i.reorderPoint()), BigDecimal.valueOf(i.reorderQty()), i.lots())));
        }

        Random rnd = new Random(7);
        LocalDate today = LocalDate.now(clock);
        int days = 20;
        // 1) cada produto recebe, no começo, o saldo final desejado mais tudo que vai sair ao longo dos dias
        int[][] plannedIssues = new int[ITEMS.size()][days];
        for (int p = 0; p < ITEMS.size(); p++) {
            Item it = ITEMS.get(p);
            int perDay = Math.max(1, (it.finalCd() + it.finalLoja() + it.reorderPoint()) / 40);
            for (int d = 0; d < days; d++) plannedIssues[p][d] = rnd.nextInt(3) == 0 ? 0 : 1 + rnd.nextInt(perDay * 2);
        }
        for (int p = 0; p < ITEMS.size(); p++) {
            Item it = ITEMS.get(p);
            Product prod = created.get(p);
            int issued = 0;
            for (int d = 0; d < days; d++) issued += plannedIssues[p][d];
            at(today.minusDays(days), 8);
            int total = it.finalCd() + it.finalLoja() + issued;
            if (total == 0) continue;
            if (it.lots()) {
                // dois lotes: um que vence logo e outro com folga (o lote "vence hoje" entra no fim do histórico)
                int soon = total / 3;
                receive(prod, cd, soon, "L" + today.getMonthValue() + "B", today.plusDays(6 + rnd.nextInt(12)));
                receive(prod, cd, total - soon, "L" + today.getMonthValue() + "C", today.plusDays(60 + rnd.nextInt(60)));
            } else {
                receive(prod, cd, total, null, null);
            }
        }
        // 2) dia a dia: saídas e algumas transferências para a loja
        for (int d = 0; d < days; d++) {
            for (int p = 0; p < ITEMS.size(); p++) {
                int q = plannedIssues[p][d];
                if (q == 0) continue;
                at(today.minusDays(days - 1 - d), 9 + rnd.nextInt(8));
                try {
                    stock.issue(new StockService.Issue(created.get(p).getId(), cd.getId(), BigDecimal.valueOf(q),
                            "Venda", "PED-" + (1000 + d * 10 + p), "operador"));
                } catch (RuntimeException e) {
                    // saldo desejado preservado: se faltar, a saída simplesmente não acontece nesse dia
                }
            }
        }
        // 3) estoque da loja: transfere do CD o que a loja deve ter
        at(today.minusDays(1), 15);
        for (int p = 0; p < ITEMS.size(); p++) {
            Item it = ITEMS.get(p);
            if (it.finalLoja() > 0) {
                try {
                    stock.transfer(new StockService.Transfer(created.get(p).getId(), cd.getId(), loja.getId(),
                            BigDecimal.valueOf(it.finalLoja()), "Reposição da loja", "operador"));
                } catch (RuntimeException ignored) {
                    // lote vencido não transfere: segue sem esse item na loja
                }
            }
        }
        // um lote que vence hoje: ainda é válido, mas pede ação (o relógio de ontem aceita o recebimento)
        at(today.minusDays(1), 16);
        for (int p : new int[] {6, 7, 8}) receive(created.get(p), cd, 3, "L" + today.getMonthValue() + "A", today);
        // 4) uma contagem de inventário com diferença
        at(today.minusDays(1), 17);
        stock.adjust(new StockService.Count(created.get(0).getId(), cd.getId(), null, BigDecimal.valueOf(ITEMS.get(0).finalCd() - 2),
                "Contagem de inventário: 2 unidades avariadas", "admin"));

        // 5) reservas e compras no "agora"
        at(today, 10);
        var r1 = reservations.reserve("PED-2201", created.get(9).getId(), cd.getId(), BigDecimal.valueOf(40), Duration.ofMinutes(45), "operador");
        reservations.reserve("PED-2202", created.get(12).getId(), cd.getId(), BigDecimal.valueOf(100), Duration.ofHours(6), "operador");
        var r3 = reservations.reserve("PED-2188", created.get(16).getId(), cd.getId(), BigDecimal.valueOf(10), Duration.ofHours(2), "operador");
        reservations.fulfill(r3.getId(), "operador");
        var r4 = reservations.reserve("PED-2190", created.get(1).getId(), cd.getId(), BigDecimal.valueOf(5), Duration.ofHours(2), "operador");
        reservations.cancel(r4.getId());
        if (r1.getId() == null) throw new IllegalStateException();

        PurchaseOrder sent = purchasing.create("Atacadão Norte Alimentos", "Reposição quinzenal de mercearia",
                List.of(new PurchaseOrderService.NewLine(created.get(1).getId(), BigDecimal.valueOf(160), 840),
                        new PurchaseOrderService.NewLine(created.get(3).getId(), BigDecimal.valueOf(180), 620),
                        new PurchaseOrderService.NewLine(created.get(5).getId(), BigDecimal.valueOf(80), 520)), "admin");
        purchasing.send(sent.getId());
        purchasing.receive(sent.getId(), cd.getId(), List.of(new PurchaseOrderService.ReceiptLine(
                sent.getLines().get(2).getId(), BigDecimal.valueOf(50), null, null)), "operador");
        purchasing.create("Higiene Brasil Distribuidora", "Rascunho: papel higiênico e creme dental",
                List.of(new PurchaseOrderService.NewLine(created.get(16).getId(), BigDecimal.valueOf(90), 1890),
                        new PurchaseOrderService.NewLine(created.get(18).getId(), BigDecimal.valueOf(240), 260)), "operador");

        clock.reset();
        log.info("demo: dados criados. Usuários admin, operador e leitura (senha em almox.demo.password)");
    }

    private void receive(Product p, Warehouse w, int qty, String lot, LocalDate expires) {
        if (qty <= 0) return;
        // um lote que já está vencido hoje foi recebido quando ainda valia: o relógio da carga está no passado
        stock.receive(new StockService.Receipt(p.getId(), w.getId(), BigDecimal.valueOf(qty), lot, expires,
                "Recebimento inicial", "NF-" + (4000 + p.getId()), "operador"));
    }

    private void at(LocalDate day, int hour) {
        clock.set(Instant.from(day.atTime(LocalTime.of(hour, 0)).atZone(clock.getZone())));
    }
}
