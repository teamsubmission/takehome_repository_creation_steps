-- Demo identities for the local dev token issuer. In production identity comes from the IdP
-- (Keycloak / Entra ID); this table is only populated by the local seed.
create table dev_user (
    id           uuid primary key,
    name         varchar(200) not null,
    role         varchar(16)  not null check (role in ('CLAIMANT', 'HANDLER', 'MANAGER')),
    market       varchar(2),
    description  varchar(200)
);
