# Operação

## Subir
```bash
ALMOX_JWT_SECRET="<32+ caracteres>" docker compose up --build
# demonstração com dados fictícios:
SPRING_PROFILES_ACTIVE=demo ALMOX_JWT_SECRET="<32+ caracteres>" docker compose up --build
```
O Flyway cria o esquema ao subir. O perfil `demo` cria usuários (`admin`, `operador`, `leitura`; senha `almox-demo-2026`,
ou `almox.demo.password`), depósitos, 22 produtos e 20 dias de histórico. **Nunca use `demo` em produção.**

## Sinais
| Endpoint | Uso |
|---|---|
| `/actuator/health/liveness` e `/readiness` | sondas do orquestrador (públicas) |
| `/actuator/prometheus` | métricas (exige login de administrador) |
| `/v3/api-docs`, `/swagger-ui.html` | contrato da API |
| `GET /api/v1/stock/reconciliation` | conferência saldo × livro (administrador); lista vazia = íntegro |

## Quando algo parece errado
| Sintoma | Verificar |
|---|---|
| Saldo diferente do esperado | `reconciliation` deve estar vazio; depois o livro: `/api/v1/movements?productId=...` |
| Alerta de reposição não chegou | `select * from outbox_events where published_at is null` e o log `almox.alertas` |
| Reserva "presa" | `select * from reservations where status='ACTIVE' and expires_at < now()`: o expirador roda a cada 30 s |
| Operação lenta num SKU | trava por produto serializa o SKU; veja `pg_stat_activity` por `FOR UPDATE` longo |

## Mais de uma instância
Funciona: o outbox usa `SKIP LOCKED`, as travas são do banco e a expiração de reserva é idempotente. Rotinas agendadas
rodam em todas as instâncias sem duplicar efeito.
