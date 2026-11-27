# ADR 0004 · FEFO compartilhado por saída, transferência e reserva

**Status:** aceita

## Decisão
`StockAllocator` é o único lugar que decide de qual saldo tirar uma quantidade: ordena por validade (lotes sem validade por
último), ignora lote vencido e só considera o que está **disponível** (saldo − reservado). Saída, transferência e reserva usam o mesmo alocador.
A reserva guarda as alocações (de qual saldo separou quanto) para cumprir ou liberar exatamente o que separou.

## Consequências
As três operações nunca discordam sobre qual lote sai. Lote vencido continua no saldo (existe fisicamente) mas não sai:
aparece no relatório de validade para descarte via ajuste, com motivo e trilha no livro.
