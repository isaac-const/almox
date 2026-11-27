# Almox

Gestão de estoque com backend sólido: **livro de movimentações imutável**, lotes com validade (**FEFO**), reservas com
expiração, pedidos de compra com recebimento parcial e alertas de reposição. O projeto de demonstração é uma distribuidora
fictícia de Teresina (22 produtos, 2 depósitos, 20 dias de histórico).

## O que faz

- **Estoque por depósito e lote.** Entrada, saída, transferência e ajuste por contagem de inventário (motivo obrigatório).
- **FEFO:** sai primeiro o lote que vence primeiro. Lote vencido nunca sai e aparece no relatório de validade.
- **Nunca negativo:** a regra vive na entidade *e* no banco (`CHECK`). Reservado nunca passa do saldo.
- **Livro imutável:** só recebe lançamentos. Um gatilho no PostgreSQL recusa `UPDATE`, `DELETE` e `TRUNCATE`; erro se corrige com novo lançamento.
- **Concorrência de verdade:** 50 compradores disputando 20 unidades vendem exatamente 20 (teste com threads).
- **Reservas** para pedidos, com validade; as vencidas liberam o estoque sozinhas.
- **Compras:** rascunho → enviado → recebimento parcial/total, que vira entrada no estoque. Tudo ou nada por recebimento.
- **Reposição:** alerta uma vez por cruzamento do ponto de reposição (outbox transacional), e geração de pedido com a quantidade sugerida.
- **Idempotência:** `Idempotency-Key` nas operações de estoque; reenviar por timeout não duplica nada.
- **Perfis:** administrador, operador e leitura. API com JWT; telas com sessão e CSRF.

## Stack

Java 21 · Spring Boot 3.5 (Web, Data JPA, Security, OAuth2 Resource Server, Validation, Actuator, Thymeleaf) · PostgreSQL 16 ·
Flyway · springdoc (OpenAPI) · Micrometer/Prometheus · JUnit 5, AssertJ, MockMvc, ArchUnit, Zonky (PostgreSQL embutido nos testes) ·
Maven · Docker · GitHub Actions.

## Rodar

```bash
ALMOX_JWT_SECRET="uma-chave-com-32-ou-mais-caracteres" docker compose up --build
# com dados de demonstração:
SPRING_PROFILES_ACTIVE=demo ALMOX_JWT_SECRET="uma-chave-com-32-ou-mais-caracteres" docker compose up --build
```

Sem Docker (precisa de um PostgreSQL vazio):

```bash
export ALMOX_DB_URL=jdbc:postgresql://localhost:5432/almox ALMOX_DB_USER=almox ALMOX_DB_PASSWORD=almox
export ALMOX_JWT_SECRET="uma-chave-com-32-ou-mais-caracteres"
mvn spring-boot:run -Dspring-boot.run.profiles=demo
```

- Telas: `http://localhost:8080` (demonstração: `admin`, `operador` ou `leitura`, senha `almox-demo-2026`)
- API: `/swagger-ui.html` e `/v3/api-docs`

## API em 30 segundos

```bash
TOKEN=$(curl -s localhost:8080/api/v1/auth/token -H 'content-type: application/json' \
  -d '{"username":"operador","password":"almox-demo-2026"}' | jq -r .accessToken)

# entrada (repetir a mesma chave devolve a resposta original, sem duplicar)
curl -s localhost:8080/api/v1/movements/receipts -H "authorization: Bearer $TOKEN" \
  -H 'content-type: application/json' -H 'Idempotency-Key: nf-4021' \
  -d '{"productId":1,"warehouseId":1,"quantity":50,"reference":"NF-4021"}'

# saída (FEFO); sem saldo → 409 com requested/available
curl -s localhost:8080/api/v1/movements/issues -H "authorization: Bearer $TOKEN" \
  -H 'content-type: application/json' -d '{"productId":1,"warehouseId":1,"quantity":8,"reason":"venda"}'

curl -s "localhost:8080/api/v1/reports/low-stock" -H "authorization: Bearer $TOKEN"
```

Erros seguem o RFC 9457 (`application/problem+json`): `404` não encontrado, `409` estoque insuficiente/conflito,
`422` regra de negócio, `400` validação (com a lista de campos).

## Testes

```bash
mvn verify     # 68 testes; sobem um PostgreSQL embutido, sem Docker
```

Cobrem o que importa em estoque: concorrência, FEFO e validade, reservas e expiração, compras tudo-ou-nada, outbox,
idempotência, perfis, CSRF, restrições do próprio banco e regras de arquitetura (ArchUnit). Detalhes e a tabela
"garantia → teste que a prova" em [docs/architecture.md](docs/architecture.md).

## Documentação

- [Arquitetura](docs/architecture.md): módulos, camadas, modelo de dados, sequência de uma saída, garantias e testes
- [Decisões (ADRs)](docs/adr): livro + saldo, trava por produto, outbox e idempotência, FEFO e reservas
- [Operação](docs/runbook.md): sinais, métricas, o que olhar quando algo parece errado

## Limites conhecidos

- A trava é por produto: operações do mesmo SKU são sequenciais (folgado para este porte; o ADR 0002 descreve o próximo passo).
- Alertas saem em log por padrão; e-mail, Slack ou fila entram implementando `AlertPublisher`.
- O custo do produto é informado por cadastro; o recebimento de compra não recalcula custo médio.
- A imagem Docker e o workflow de CI estão escritos mas não foram executados no ambiente de desenvolvimento do autor.
