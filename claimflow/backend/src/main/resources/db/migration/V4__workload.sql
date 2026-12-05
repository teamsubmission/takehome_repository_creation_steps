-- Workload module: staff reference data + a denormalised projection built from claim events (CQRS-lite).

create table team (
    id      uuid primary key,
    name    varchar(100) not null,
    market  varchar(2)   not null
);

create table staff_member (
    id       uuid primary key,
    name     varchar(200) not null,
    role     varchar(16)  not null check (role in ('HANDLER', 'MANAGER')),
    market   varchar(2),                    -- null = regional manager
    team_id  uuid references team (id)
);
create index ix_staff_market_role on staff_member (market, role);

create table claim_projection (
    claim_id       uuid primary key,
    claim_number   varchar(24)    not null,
    market         varchar(2)     not null,
    type           varchar(16)    not null,
    stage          varchar(32)    not null,
    handler_id     uuid,
    reserve        numeric(19, 4) not null,
    currency       varchar(3)      not null,
    submitted_at   timestamptz    not null,
    decided_at     timestamptz,
    closed_at      timestamptz,
    last_sequence  bigint         not null,  -- drop stale/replayed events
    last_event_at  timestamptz    not null
);
-- Exposure and team views: aggregate open claims by market.
create index ix_projection_market_stage on claim_projection (market, stage);
-- My workload / per-handler counts.
create index ix_projection_handler_stage on claim_projection (handler_id, stage);
-- Throughput: decisions in the last N days.
create index ix_projection_decided_at on claim_projection (decided_at) where decided_at is not null;
