-- Esquema inicial do Almox.
-- As restrições do banco são a última linha de defesa: mesmo que um bug no código tente gravar um
-- saldo negativo ou uma reserva maior que o saldo, o PostgreSQL recusa.

create table users (
    id            bigserial primary key,
    username      varchar(60)  not null unique,
    password_hash varchar(100) not null,
    full_name     varchar(120) not null,
    role          varchar(20)  not null check (role in ('ADMIN', 'OPERATOR', 'VIEWER')),
    created_at    timestamptz  not null default now()
);

create table products (
    id                 bigserial primary key,
    sku                varchar(40)    not null unique,
    name               varchar(160)   not null,
    category           varchar(60)    not null,
    unit               varchar(8)     not null check (unit in ('UN', 'KG', 'L', 'M', 'CX')),
    unit_cost_cents    bigint         not null default 0 check (unit_cost_cents >= 0),
    reorder_point      numeric(18, 3) not null default 0 check (reorder_point >= 0),
    reorder_quantity   numeric(18, 3) not null default 0 check (reorder_quantity >= 0),
    tracks_lots        boolean        not null default false,
    active             boolean        not null default true,
    low_stock_notified boolean        not null default false,
    version            bigint         not null default 0,
    created_at         timestamptz    not null default now(),
    updated_at         timestamptz    not null default now()
);
create index ix_products_category on products (category);

create table warehouses (
    id     bigserial primary key,
    code   varchar(20)  not null unique,
    name   varchar(120) not null,
    active boolean      not null default true
);

create table lots (
    id          bigserial primary key,
    product_id  bigint       not null references products (id),
    code        varchar(60)  not null,
    expires_on  date,
    received_at timestamptz  not null default now(),
    unique (product_id, code)
);
create index ix_lots_expiry on lots (expires_on) where expires_on is not null;

-- Saldo materializado por (produto, depósito, lote). O livro de movimentações é a fonte da verdade;
-- este saldo existe para consulta rápida e é reconciliável com o livro (veja ReconciliationService).
create table stock_balances (
    id           bigserial primary key,
    product_id   bigint         not null references products (id),
    warehouse_id bigint         not null references warehouses (id),
    lot_id       bigint         references lots (id),
    on_hand      numeric(18, 3) not null default 0 check (on_hand >= 0),
    reserved     numeric(18, 3) not null default 0 check (reserved >= 0),
    version      bigint         not null default 0,
    constraint ck_reserved_within_on_hand check (reserved <= on_hand)
);
-- coalesce: lote nulo também precisa ser único (NULL não é igual a NULL em índice único comum)
create unique index uq_balance on stock_balances (product_id, warehouse_id, coalesce(lot_id, 0));
create index ix_balance_product on stock_balances (product_id);

-- Livro de movimentações: só recebe INSERT. Nunca se edita nem se apaga; erro se corrige com novo movimento.
create table stock_movements (
    id             bigserial primary key,
    product_id     bigint         not null references products (id),
    warehouse_id   bigint         not null references warehouses (id),
    lot_id         bigint         references lots (id),
    type           varchar(20)    not null check (type in
                      ('RECEIPT', 'ISSUE', 'TRANSFER_IN', 'TRANSFER_OUT', 'ADJUSTMENT_IN', 'ADJUSTMENT_OUT')),
    quantity       numeric(18, 3) not null check (quantity > 0),
    reason         varchar(200),
    reference      varchar(80),
    transfer_group uuid,
    created_by     varchar(60)    not null,
    created_at     timestamptz    not null
);
create index ix_movements_product_time on stock_movements (product_id, created_at desc);
create index ix_movements_time on stock_movements (created_at desc);
create index ix_movements_reference on stock_movements (reference) where reference is not null;

create table reservations (
    id           bigserial primary key,
    order_ref    varchar(80)    not null,
    product_id   bigint         not null references products (id),
    warehouse_id bigint         not null references warehouses (id),
    quantity     numeric(18, 3) not null check (quantity > 0),
    status       varchar(12)    not null check (status in ('ACTIVE', 'FULFILLED', 'CANCELLED', 'EXPIRED')),
    expires_at   timestamptz    not null,
    created_by   varchar(60)    not null,
    created_at   timestamptz    not null
);
-- no máximo uma reserva ATIVA por pedido, produto e depósito
create unique index uq_reservation_active on reservations (order_ref, product_id, warehouse_id) where status = 'ACTIVE';
create index ix_reservations_due on reservations (expires_at) where status = 'ACTIVE';

create table reservation_allocations (
    id             bigserial primary key,
    reservation_id bigint         not null references reservations (id) on delete cascade,
    balance_id     bigint         not null references stock_balances (id),
    quantity       numeric(18, 3) not null check (quantity > 0)
);
create index ix_allocations_reservation on reservation_allocations (reservation_id);

create sequence po_number_seq start 1;

create table purchase_orders (
    id         bigserial primary key,
    number     varchar(30)  not null unique,
    supplier   varchar(160) not null,
    status     varchar(20)  not null check (status in ('DRAFT', 'SENT', 'PARTIALLY_RECEIVED', 'RECEIVED', 'CANCELLED')),
    notes      varchar(300),
    created_by varchar(60)  not null,
    created_at timestamptz  not null,
    sent_at    timestamptz,
    version    bigint       not null default 0
);

create table purchase_order_lines (
    id                bigserial primary key,
    purchase_order_id bigint         not null references purchase_orders (id) on delete cascade,
    product_id        bigint         not null references products (id),
    ordered_qty       numeric(18, 3) not null check (ordered_qty > 0),
    received_qty      numeric(18, 3) not null default 0 check (received_qty >= 0),
    unit_cost_cents   bigint         not null check (unit_cost_cents >= 0),
    constraint ck_received_within_ordered check (received_qty <= ordered_qty)
);
create index ix_po_lines_po on purchase_order_lines (purchase_order_id);

-- Idempotência: repetir a mesma requisição (mesma chave) devolve a resposta original em vez de duplicar o efeito.
create table idempotency_keys (
    key           varchar(80)  primary key,
    request_hash  varchar(64)  not null,
    response_json text         not null,
    created_at    timestamptz  not null
);

-- Outbox: o evento nasce na mesma transação da mudança de estoque e é publicado depois, sem perda.
create table outbox_events (
    id           bigserial primary key,
    type         varchar(40) not null,
    aggregate_id bigint      not null,
    payload      text        not null,
    created_at   timestamptz not null,
    published_at timestamptz,
    attempts     integer     not null default 0
);
create index ix_outbox_pending on outbox_events (id) where published_at is null;
