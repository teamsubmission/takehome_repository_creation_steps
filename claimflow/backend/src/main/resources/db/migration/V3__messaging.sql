-- Transactional outbox: written in the same transaction as the aggregate change, relayed to Kafka.
create table outbox_event (
    id              bigserial primary key,               -- relay order
    event_id        uuid         not null unique,
    aggregate_id    uuid         not null,               -- Kafka key: per-claim ordering
    event_type      varchar(64)  not null,
    envelope        jsonb        not null,
    correlation_id  varchar(64),
    created_at      timestamptz  not null,
    published_at    timestamptz,
    attempts        int          not null default 0,
    last_error      text
);
-- The relay only ever scans unpublished rows in id order; partial index keeps that tiny.
create index ix_outbox_unpublished on outbox_event (id) where published_at is null;

-- Idempotent consumers: a duplicate delivery hits the PK and is skipped.
create table processed_event (
    event_id      uuid        not null,
    consumer      varchar(64) not null,
    processed_at  timestamptz not null,
    primary key (event_id, consumer)
);
