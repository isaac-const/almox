package dev.almox.common;

import java.math.BigDecimal;
import org.springframework.http.HttpStatus;

/** Erros de negócio. Cada um sabe o status HTTP que o representa. */
public abstract class DomainException extends RuntimeException {
    private final HttpStatus status;
    private final String title;

    protected DomainException(HttpStatus status, String title, String message) {
        super(message);
        this.status = status;
        this.title = title;
    }

    public HttpStatus status() { return status; }
    public String title() { return title; }

    public static class NotFound extends DomainException {
        public NotFound(String what) { super(HttpStatus.NOT_FOUND, "Não encontrado", what + " não encontrado(a)"); }
    }

    public static class BusinessRule extends DomainException {
        public BusinessRule(String message) { super(HttpStatus.UNPROCESSABLE_ENTITY, "Regra de negócio violada", message); }
    }

    public static class Conflict extends DomainException {
        public Conflict(String message) { super(HttpStatus.CONFLICT, "Conflito", message); }
    }

    public static class InsufficientStock extends DomainException {
        private final BigDecimal available;
        private final BigDecimal requested;

        public InsufficientStock(BigDecimal requested, BigDecimal available) {
            super(HttpStatus.CONFLICT, "Estoque insuficiente",
                    "Pedido de " + requested.stripTrailingZeros().toPlainString()
                            + " mas só há " + available.stripTrailingZeros().toPlainString() + " disponível");
            this.available = available;
            this.requested = requested;
        }

        public BigDecimal available() { return available; }
        public BigDecimal requested() { return requested; }
    }
}
