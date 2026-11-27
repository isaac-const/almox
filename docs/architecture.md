# Arquitetura

Aplicação monolítica modular (Spring Boot 3, Java 21). Cada **módulo** é um pacote de negócio com suas camadas internas;
as regras de dependência são verificadas por testes de arquitetura (ArchUnit) a cada build.

```mermaid
flowchart TB
  subgraph Entradas
    UI[Telas Thymeleaf<br/>sessão + CSRF]
    API[API REST<br/>JWT + perfis]
  end
  UI --> SVC
  API --> SVC
  subgraph SVC[Serviços de aplicação]
    direction LR
    ST[stock] --> CA[catalog]
    ST --> WH[warehouse]
    ST --> AL[alerts · outbox]
    RS[reservation] --> ST
    PU[purchasing] --> ST
  end
  SVC --> PG[(PostgreSQL<br/>Flyway · restrições · gatilho)]
  AL -. dispatcher agendado .-> OUT[AlertPublisher<br/>log, e-mail, fila...]
```

| Módulo | Responsabilidade |
|---|---|
| `catalog` | Produtos: SKU, unidade, custo, ponto e quantidade de reposição, controle de lote. |
| `warehouse` | Depósitos. |
| `stock` | **O núcleo.** Saldos, livro de movimentações, lotes (FEFO), alocação, conferência saldo × livro, modelos de leitura. |
| `reservation` | Separar estoque para pedidos, com validade e liberação automática. |
| `purchasing` | Pedidos de compra e recebimento parcial que alimenta o estoque. |
| `alerts` | Outbox transacional e publicação de alertas de reposição. |
| `idempotency` | `Idempotency-Key` nas operações que mudam estoque. |
| `security` | Usuários, perfis, JWT. |
| `web` | Telas. Só traduzem formulário em chamada de serviço. |

Camadas dentro de cada módulo: `domain` (entidades e regras) · `repo` (acesso a dados) · `service` (casos de uso, transações) ·
`api` (REST). Regras checadas em `ArchitectureTest`: o domínio não conhece as camadas externas; controladores não tocam
repositórios; módulos não formam ciclos (reserva e compra usam o estoque, nunca o contrário); injeção só por construtor.

## Modelo de dados

```mermaid
erDiagram
  products ||--o{ lots : tem
  products ||--o{ stock_balances : saldo
  warehouses ||--o{ stock_balances : guarda
  lots |o--o{ stock_balances : "por lote"
  stock_balances }o--|| stock_movements : "soma do livro"
  products ||--o{ stock_movements : movimenta
  reservations ||--|{ reservation_allocations : separa
  reservation_allocations }o--|| stock_balances : "de qual saldo"
  purchase_orders ||--|{ purchase_order_lines : itens
  purchase_order_lines }o--|| products : compra
```

- `stock_movements` é o **livro**: só `INSERT`. Um gatilho no banco recusa `UPDATE`, `DELETE` e `TRUNCATE`.
- `stock_balances` é o **saldo materializado** por (produto, depósito, lote). `ReconciliationService` prova que cada
  saldo é igual à soma do livro; o teste de concorrência roda essa conferência no fim.
- Restrições do banco: saldo ≥ 0, reservado ≤ saldo, recebido ≤ pedido, reserva ativa única por pedido/produto/depósito.

## Como uma saída funciona

```mermaid
sequenceDiagram
  participant C as Cliente (API/tela)
  participant I as IdempotencyService
  participant S as StockService
  participant DB as PostgreSQL
  C->>I: POST /movements/issues (Idempotency-Key)
  alt chave já usada, mesmo corpo
    I-->>C: resposta original (nada se repete)
  else nova
    I->>S: issue(...)
    S->>DB: SELECT produto FOR UPDATE (serializa o produto)
    S->>DB: lotes disponíveis em ordem FEFO, sem vencidos
    S->>DB: baixa saldo (regra na entidade) + INSERT no livro
    S->>DB: confere ponto de reposição (cria evento no outbox)
    S-->>I: movimentos
    I->>DB: grava chave + resposta (mesma transação)
    I-->>C: 201
  end
```

## Garantias e onde estão testadas

| Garantia | Mecanismo | Teste |
|---|---|---|
| 50 compradores disputando 20 unidades vendem exatamente 20 | trava do produto + regra na entidade | `ConcurrencyTest.fiftyBuyers...` |
| Transferências opostas simultâneas não travam | uma trava por produto, nunca por saldo | `opposingTransfersNeverDeadlock...` |
| Reserva e saída não superlotam o mesmo estoque | mesma trava | `reservationsAndIssuesCompeting...` |
| Saldo nunca fica negativo, nem por SQL direto | `CHECK` no banco | `theDatabaseItselfRefuses...` |
| O livro não se altera | gatilho no banco | `theDatabaseItselfRefuses...` |
| Lote que vence primeiro sai primeiro; vencido nunca sai | `findFefoCandidates` | `issuesLeaveTheLotThatExpiresFirst`, `expiredLotsNeverLeave` |
| Reenviar uma requisição não duplica o efeito | `Idempotency-Key` na mesma transação | `ApiTest.repeatingARequest...` |
| Alerta de reposição sai uma vez por cruzamento | flag no produto + outbox | `OutboxAlertTest` |
| Evento nunca existe sem a mudança que o gerou | outbox na mesma transação (`MANDATORY`) | `noEventIsStoredWhenTheStockChangeFails` |
| Reserva vencida libera o estoque sozinha | `ReservationExpirer` | `reservationsPastTheirDeadline...` |
| Recebimento é tudo ou nada | uma transação por pedido | `aFailureInTheSecondLine...` |
| Dois recebimentos simultâneos do mesmo pedido: só um passa | `FOR UPDATE` no pedido | `twoSimultaneousReceipts...` |
| Operador não cadastra produto; leitor não escreve | filtro de URL + `@PreAuthorize` | `ApiTest.rolesDecideWhoCanWrite` |
| POST de formulário sem token CSRF é recusado | Spring Security | `UiTest.postsWithoutCsrf...` |
