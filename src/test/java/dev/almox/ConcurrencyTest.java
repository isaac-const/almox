package dev.almox;

import static org.assertj.core.api.Assertions.assertThat;

import dev.almox.catalog.domain.Product;
import dev.almox.common.DomainException;
import dev.almox.reservation.service.ReservationService;
import dev.almox.stock.service.ReconciliationService;
import dev.almox.stock.service.StockService;
import dev.almox.support.IntegrationTest;
import dev.almox.warehouse.domain.Warehouse;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;

/** Estas são as garantias que mais importam em estoque: várias pessoas mexendo ao mesmo tempo sem perder nem criar saldo. */
class ConcurrencyTest extends IntegrationTest {
    @Autowired ReconciliationService reconciliation;
    @Autowired ReservationService reservations;

    private final AtomicInteger ok = new AtomicInteger();
    private final AtomicInteger insufficient = new AtomicInteger();

    /** Dispara as tarefas todas juntas (largada sincronizada) e espera terminar. */
    private void race(int threads, List<Callable<Void>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Void>> futures = new ArrayList<>();
        for (Callable<Void> t : tasks) {
            futures.add(pool.submit(() -> {
                start.await();
                return t.call();
            }));
        }
        start.countDown();
        for (Future<Void> f : futures) f.get(60, TimeUnit.SECONDS);
        pool.shutdown();
        assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
    }

    private Callable<Void> issueOne(Product p, Warehouse w) {
        return () -> {
            try {
                stock.issue(new StockService.Issue(p.getId(), w.getId(), BigDecimal.ONE, "venda", null, "t"));
                ok.incrementAndGet();
            } catch (DomainException.InsufficientStock e) {
                insufficient.incrementAndGet();
            }
            return null;
        };
    }

    @Test @Timeout(90)
    void fiftyBuyersFightingForTwentyUnitsSellExactlyTwenty() throws Exception {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1");
        receive(p, cd, 20);
        race(16, java.util.stream.IntStream.range(0, 50).mapToObj(i -> issueOne(p, cd)).toList());
        assertThat(ok.get()).isEqualTo(20);
        assertThat(insufficient.get()).isEqualTo(30);
        assertThat(onHand(p)).isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject("select count(*) from stock_movements where type = 'ISSUE'", Integer.class)).isEqualTo(20);
        assertThat(reconciliation.check()).isEmpty();
    }

    @Test @Timeout(90)
    void opposingTransfersNeverDeadlockAndTheTotalIsConserved() throws Exception {
        Warehouse a = warehouse("A");
        Warehouse b = warehouse("B");
        Product p = product("A-1");
        receive(p, a, 100);
        receive(p, b, 100);
        List<Callable<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            Warehouse from = i % 2 == 0 ? a : b;
            Warehouse to = i % 2 == 0 ? b : a;
            tasks.add(() -> {
                stock.transfer(new StockService.Transfer(p.getId(), from.getId(), to.getId(), BigDecimal.TEN, "balanceamento", "t"));
                return null;
            });
        }
        race(12, tasks);
        assertThat(onHand(p)).isEqualByComparingTo("200");
        assertThat(reconciliation.check()).isEmpty();
    }

    @Test @Timeout(90)
    void reservationsAndIssuesCompetingForTheSameStockNeverOverbook() throws Exception {
        Warehouse cd = warehouse("CD");
        Product p = product("A-1");
        receive(p, cd, 20);
        AtomicInteger reserved = new AtomicInteger();
        List<Callable<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            final int n = i;
            tasks.add(i % 2 == 0 ? issueOne(p, cd) : () -> {
                try {
                    reservations.reserve("PED-" + n, p.getId(), cd.getId(), BigDecimal.ONE, Duration.ofHours(1), "t");
                    reserved.incrementAndGet();
                } catch (DomainException.InsufficientStock e) {
                    insufficient.incrementAndGet();
                }
                return null;
            });
        }
        race(16, tasks);
        // 20 unidades no total: saídas + reservas bem-sucedidas nunca passam de 20
        assertThat(ok.get() + reserved.get()).isLessThanOrEqualTo(20);
        assertThat(ok.get() + reserved.get() + insufficient.get()).isEqualTo(40);
        assertThat(available(p).signum()).isGreaterThanOrEqualTo(0);
        assertThat(onHand(p)).isEqualByComparingTo(BigDecimal.valueOf(20 - ok.get()));
        assertThat(jdbc.queryForObject("select coalesce(sum(reserved),0) from stock_balances", BigDecimal.class))
                .isEqualByComparingTo(BigDecimal.valueOf(reserved.get()));
        assertThat(reconciliation.check()).isEmpty();
    }
}
