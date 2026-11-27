# ADR 0003 · Outbox transacional e idempotência

**Status:** aceita

## Decisão
- Alertas de reposição são gravados em `outbox_events` **na mesma transação** da mudança de estoque
  (`Propagation.MANDATORY`: sem transação, não grava). Um `OutboxDispatcher` agendado publica com
  `FOR UPDATE SKIP LOCKED` e marca como publicado; se o destino falhar, o evento fica e tenta de novo (entrega "pelo menos uma vez").
- O alerta sai **uma vez por cruzamento** do ponto de reposição (flag `low_stock_notified`), e rearma quando o estoque volta acima.
- Operações que mudam estoque aceitam `Idempotency-Key`. A chave é gravada com a resposta **na mesma transação** da
  operação; repetir devolve a resposta original, e a mesma chave com outro corpo é erro 409.

## Consequências
Sem alerta perdido nem alerta de algo que não aconteceu; cliente que reenvia por timeout não duplica entrada nem saída.
Quem consome os alertas precisa tolerar repetição (entrega ao menos uma vez).
