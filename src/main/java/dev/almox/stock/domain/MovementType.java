package dev.almox.stock.domain;

public enum MovementType {
    RECEIPT(1, "Entrada"),
    ISSUE(-1, "Saída"),
    TRANSFER_IN(1, "Transferência (entrada)"),
    TRANSFER_OUT(-1, "Transferência (saída)"),
    ADJUSTMENT_IN(1, "Ajuste (+)"),
    ADJUSTMENT_OUT(-1, "Ajuste (−)");

    private final int sign;
    private final String label;

    MovementType(int sign, String label) {
        this.sign = sign;
        this.label = label;
    }

    /** +1 se aumenta o saldo, -1 se diminui. */
    public int sign() { return sign; }

    public String label() { return label; }
}
