# ADR 0001 · Livro de movimentações imutável + saldo materializado

**Status:** aceita

## Contexto
Estoque precisa de duas coisas ao mesmo tempo: saber **quanto há agora** (rápido) e **como chegou até aqui** (auditável).

## Decisão
- O **livro** (`stock_movements`) é a fonte da verdade e só recebe `INSERT`. Um gatilho no PostgreSQL recusa `UPDATE`,
  `DELETE` e `TRUNCATE`. Erro se corrige com um novo movimento (ajuste), nunca editando o passado.
- O **saldo** (`stock_balances`) é uma projeção do livro, atualizada na mesma transação, para leitura rápida.
- `ReconciliationService` compara os dois e lista divergências; é usada nos testes de concorrência e exposta para o administrador.

## Consequências
- ✅ Trilha de auditoria completa e à prova de edição (inclusive por quem tem acesso ao banco, via gatilho).
- ✅ Saldos conferíveis a qualquer momento.
- ⚠️ Duas escritas por operação. Aceitável: é o que dá consistência, e as duas estão na mesma transação.
