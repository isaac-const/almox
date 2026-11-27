# ADR 0002 · Uma trava por produto, não por saldo

**Status:** aceita

## Contexto
Saída, transferência, reserva e ajuste alteram vários saldos (um por depósito e lote). Travar saldo a saldo pode causar
deadlock (a transferência A→B e a B→A pegam as mesmas linhas em ordem oposta) e deixa a lógica de alocação sujeita a corridas.

## Decisão
Toda operação que muda estoque de um produto começa com `SELECT ... FOR UPDATE` na linha do **produto**
(`ProductRepository#findByIdForUpdate`). Operações do mesmo produto se serializam; de produtos diferentes correm em paralelo.
O `@Version` dos saldos fica como segunda defesa.

## Consequências
- ✅ Sem deadlock entre saldos; alocação FEFO consistente; regra simples de raciocinar.
- ✅ Provado por teste: 50 saídas concorrentes de 1 unidade sobre 20 vendem exatamente 20; transferências opostas terminam.
- ⚠️ Vazão por produto é sequencial. Para estoque de loja/distribuidora isso é folgado; se um único SKU virar gargalo,
  o próximo passo é particionar a trava por (produto, depósito) com ordem fixa de aquisição.
