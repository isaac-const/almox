package dev.almox.catalog.domain;

public enum Unit {
    UN("unidade"), KG("quilo"), L("litro"), M("metro"), CX("caixa");

    private final String label;

    Unit(String label) { this.label = label; }

    public String label() { return label; }
}
