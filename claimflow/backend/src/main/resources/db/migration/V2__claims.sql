-- Claims module. Owns the Claim aggregate: claim + status changes + information requests + reserve movements.
-- No FK to policy/policy_holder on purpose: modules must stay extractable. Policy and claimant details are
-- snapshotted onto the claim at first notice of loss (which is also the correct insurance semantics).

create extension if not exists pg_trgm;

create table claim (
    id                   uuid primary key,
    claim_number         varchar(24)    not null unique,
    policy_id            uuid           not null,
    policy_number        varchar(32)    not null,
    claimant_id          uuid           not null,
    claimant_name        varchar(200)   not null,
    type                 varchar(16)    not null check (type in ('MOTOR', 'PROPERTY')),
    market               varchar(2)     not null check (market in ('SG', 'HK', 'AU', 'MY', 'TH', 'ID')),
    currency             varchar(3)      not null,
    incident_date        date           not null,
    reported_at          timestamptz    not null,
    description          text           not null,
    location             varchar(255)   not null,
    status               varchar(32)    not null check (status in ('SUBMITTED', 'UNDER_REVIEW', 'AWAITING_INFORMATION',
                                                                   'APPROVED', 'REJECTED', 'SETTLED', 'WITHDRAWN')),
    assigned_handler_id  uuid,
    estimated_loss       numeric(19, 4) not null check (estimated_loss > 0),
    maximum_payable      numeric(19, 4) not null check (maximum_payable >= 0),
    reserve_amount       numeric(19, 4) not null check (reserve_amount >= 0),
    approved_amount      numeric(19, 4),
    decision_outcome     varchar(16) check (decision_outcome in ('APPROVED', 'REJECTED')),
    decision_amount      numeric(19, 4),
    decision_reason      varchar(32),
    decision_notes       text,
    decided_by           uuid,
    decided_at           timestamptz,
    payment_reference    varchar(64),
    event_sequence       bigint         not null,
    version              bigint         not null,   -- optimistic locking (@Version)
    created_at           timestamptz    not null,
    updated_at           timestamptz    not null,
    check (approved_amount is null or approved_amount <= maximum_payable)
);

-- Staff queue default: scoped to a market, optionally filtered by status, newest first.
create index ix_claim_market_status_reported on claim (market, status, reported_at desc);
-- "Assigned to me" / per-handler filter, usually combined with status.
create index ix_claim_handler_status on claim (assigned_handler_id, status) where assigned_handler_id is not null;
-- Claimant's "my claims", newest first.
create index ix_claim_claimant_reported on claim (claimant_id, reported_at desc);
-- Regional (all-market) queue sorted/filtered by reported date.
create index ix_claim_reported_at on claim (reported_at desc);
-- Free-text "contains" search (q=) over claim number, policy number and claimant name: trigram GIN
-- supports LIKE '%x%', which a btree cannot.
create index ix_claim_number_trgm on claim using gin (lower(claim_number) gin_trgm_ops);
create index ix_claim_policy_number_trgm on claim using gin (lower(policy_number) gin_trgm_ops);
create index ix_claim_claimant_name_trgm on claim using gin (lower(claimant_name) gin_trgm_ops);

create table claim_status_change (
    id           bigserial primary key,
    claim_id     uuid        not null references claim (id),
    from_status  varchar(32),
    to_status    varchar(32) not null,
    actor_id     uuid        not null,
    reason       text,
    occurred_at  timestamptz not null
);
-- Timeline for claim detail, in insertion order.
create index ix_status_change_claim on claim_status_change (claim_id, id);

create table claim_information_request (
    id            uuid primary key,
    claim_id      uuid        not null references claim (id),
    question      text        not null,
    requested_by  uuid        not null,
    requested_at  timestamptz not null,
    response      text,
    responded_at  timestamptz,
    status        varchar(16) not null check (status in ('OPEN', 'ANSWERED'))
);
create index ix_info_request_claim on claim_information_request (claim_id);
-- Backstop for the aggregate invariant: at most one open request per claim.
create unique index ux_info_request_one_open on claim_information_request (claim_id) where status = 'OPEN';

create table claim_reserve_movement (
    id               bigserial primary key,
    claim_id         uuid           not null references claim (id),
    previous_amount  numeric(19, 4) not null,
    new_amount       numeric(19, 4) not null,
    currency         varchar(3)      not null,
    reason           text           not null,
    actor_id         uuid           not null,
    occurred_at      timestamptz    not null
);
create index ix_reserve_movement_claim on claim_reserve_movement (claim_id, id);

-- Gap-free, human-readable claim numbers per market and year. Row-level lock for the duration of the
-- submitting transaction; acceptable at FNOL volumes (see docs/next-steps.md for the high-volume option).
create table claim_number_sequence (
    market      varchar(2) not null,
    year        int        not null,
    last_value  bigint     not null,
    primary key (market, year)
);

-- Idempotency-Key for POST /claims, scoped per claimant.
create table idempotency_key (
    claimant_id      uuid        not null,
    idempotency_key  varchar(64) not null,
    request_hash     varchar(64)  not null,
    claim_id         uuid        not null references claim (id),
    created_at       timestamptz not null,
    primary key (claimant_id, idempotency_key)
);
