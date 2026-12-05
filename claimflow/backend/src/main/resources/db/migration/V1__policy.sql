-- Policy module: read-only reference data (owned by a policy admin system in reality).

create table policy_holder (
    id          uuid primary key,
    full_name   varchar(200) not null,
    email       varchar(254) not null,
    phone       varchar(40),
    market      varchar(2)   not null,
    created_at  timestamptz  not null default now()
);

create table policy (
    id              uuid primary key,
    policy_number   varchar(32)    not null unique,  -- unique index serves FNOL lookup by number
    holder_id       uuid           not null references policy_holder (id),
    product         varchar(16)    not null check (product in ('MOTOR', 'PROPERTY')),
    market          varchar(2)     not null check (market in ('SG', 'HK', 'AU', 'MY', 'TH', 'ID')),
    currency        varchar(3)      not null,
    sum_insured     numeric(19, 4) not null check (sum_insured > 0),
    excess          numeric(19, 4) not null check (excess >= 0),
    effective_from  date           not null,
    expires_on      date           not null,
    status          varchar(16)    not null check (status in ('ACTIVE', 'LAPSED', 'CANCELLED')),
    check (expires_on >= effective_from)
);

-- "My policies" for a claimant.
create index ix_policy_holder on policy (holder_id);
