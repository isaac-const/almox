package dev.almox.web;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import org.springframework.stereotype.Component;

/** Formatação em português do Brasil para as telas (acessível nos templates como {@code @fmt}). */
@Component("fmt")
public class Fmt {
    private static final Locale PT_BR = Locale.of("pt", "BR");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_SHORT = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM HH:mm");
    private final Clock clock;

    public Fmt(Clock clock) {
        this.clock = clock;
    }

    public String money(long cents) {
        DecimalFormat f = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(PT_BR));
        return "R$ " + f.format(cents / 100.0);
    }

    public String moneyCompact(long cents) {
        double v = cents / 100.0;
        DecimalFormat f = new DecimalFormat(v >= 100_000 ? "#,##0" : "#,##0.00", DecimalFormatSymbols.getInstance(PT_BR));
        return "R$ " + f.format(v);
    }

    /** Quantidade sem zeros inúteis: 12,500 vira "12,5"; 3,000 vira "3". */
    /** Subtotal de uma linha (quantidade × custo unitário), já formatado. */
    public String lineTotal(BigDecimal qty, long unitCostCents) {
        return money(qty.multiply(BigDecimal.valueOf(unitCostCents)).setScale(0, java.math.RoundingMode.HALF_UP).longValue());
    }

    public String qty(BigDecimal q) {
        if (q == null) return "";
        BigDecimal s = q.stripTrailingZeros();
        if (s.scale() < 0) s = s.setScale(0);
        DecimalFormat f = new DecimalFormat("#,##0.###", DecimalFormatSymbols.getInstance(PT_BR));
        return f.format(s);
    }

    public String date(LocalDate d) { return d == null ? "-" : d.format(DATE); }

    public String dateShort(LocalDate d) { return d == null ? "" : d.format(DATE_SHORT); }

    public String dateTime(Instant i) { return i == null ? "-" : i.atZone(clock.getZone()).format(DATE_TIME); }

    /** "vence em 5 dias", "vence hoje", "vencido há 3 dias". */
    public String expiry(LocalDate d) {
        if (d == null) return "sem validade";
        long days = ChronoUnit.DAYS.between(LocalDate.now(clock), d);
        if (days < 0) return "vencido há " + (-days) + (days == -1 ? " dia" : " dias");
        if (days == 0) return "vence hoje";
        return "vence em " + days + (days == 1 ? " dia" : " dias");
    }

    public boolean expired(LocalDate d) { return d != null && d.isBefore(LocalDate.now(clock)); }

    public boolean expiringSoon(LocalDate d) { return d != null && !d.isAfter(LocalDate.now(clock).plusDays(30)); }

    public String ago(Instant at) {
        if (at == null) return "";
        long m = ChronoUnit.MINUTES.between(at, clock.instant());
        if (m < 1) return "agora";
        if (m < 60) return m + " min";
        if (m < 1440) return (m / 60) + " h";
        return (m / 1440) + " d";
    }

    /** Tempo até um instante futuro, para "expira em". */
    public String until(Instant at) {
        long m = ChronoUnit.MINUTES.between(clock.instant(), at);
        if (m <= 0) return "vencida";
        if (m < 60) return "em " + m + " min";
        if (m < 1440) return "em " + (m / 60) + " h";
        return "em " + (m / 1440) + " d";
    }

    public int percent(BigDecimal part, BigDecimal whole) {
        if (whole == null || whole.signum() <= 0) return 0;
        return Math.max(0, Math.min(100, part.multiply(BigDecimal.valueOf(100)).divide(whole, 0, java.math.RoundingMode.HALF_UP).intValue()));
    }

    public ZoneId zone() { return clock.getZone(); }
}
