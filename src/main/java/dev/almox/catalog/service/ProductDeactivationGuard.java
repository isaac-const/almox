package dev.almox.catalog.service;

import dev.almox.catalog.domain.Product;

/**
 * Porta para outros módulos vetarem a desativação de um produto (ex.: ainda há saldo em estoque).
 * O catálogo não conhece o estoque: o estoque é que implementa esta interface, o que evita dependência circular.
 */
public interface ProductDeactivationGuard {
    /** Lança {@link dev.almox.common.DomainException.BusinessRule} se o produto não puder ser desativado. */
    void check(Product product);
}
