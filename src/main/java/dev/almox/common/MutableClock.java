package dev.almox.common;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Relógio da aplicação. Em produção segue o relógio do sistema; nos testes e na carga de demonstração
 * dá para fixar e avançar o tempo, o que torna validade de lotes e expiração de reservas determinísticas.
 */
public class MutableClock extends Clock {
    private volatile Instant fixed;
    private final ZoneId zone;

    public MutableClock(ZoneId zone) {
        this.zone = zone;
    }

    public static MutableClock system() {
        return new MutableClock(ZoneOffset.UTC);
    }

    public void set(Instant instant) {
        this.fixed = instant;
    }

    public void advance(Duration d) {
        this.fixed = instant().plus(d);
    }

    public void reset() {
        this.fixed = null;
    }

    @Override public ZoneId getZone() { return zone; }

    @Override public Clock withZone(ZoneId z) {
        MutableClock c = new MutableClock(z);
        c.fixed = this.fixed;
        return c;
    }

    @Override public Instant instant() {
        Instant f = fixed;
        return f != null ? f : Instant.now();
    }
}
