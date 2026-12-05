-- Notification module: record of claimant notifications. Delivery is stubbed (log only).
create table notification (
    id            uuid primary key,
    event_id      uuid         not null unique,
    claim_id      uuid         not null,
    claim_number  varchar(24)  not null,
    claimant_id   uuid         not null,
    event_type    varchar(64)  not null,
    channel       varchar(16)  not null,
    message       text         not null,
    created_at    timestamptz  not null
);
-- Claimant's notification feed, newest first.
create index ix_notification_claimant on notification (claimant_id, created_at desc);
