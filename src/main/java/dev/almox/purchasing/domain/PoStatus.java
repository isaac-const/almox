package dev.almox.purchasing.domain;

public enum PoStatus {
    DRAFT("Rascunho"), SENT("Enviado"), PARTIALLY_RECEIVED("Recebido em parte"), RECEIVED("Recebido"), CANCELLED("Cancelado");

    private final String label;

    PoStatus(String label) { this.label = label; }

    public String label() { return label; }
}
