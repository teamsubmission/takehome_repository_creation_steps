-- Local/demo reference data. Repeatable and idempotent (ON CONFLICT DO NOTHING).
-- Ids are deterministic (md5 of a natural key) so demo scripts and tests can rely on them.
-- Claims are NOT seeded here: they are generated through the domain by LocalClaimSeeder so every
-- seeded claim obeys the same invariants and flows through the outbox -> Kafka -> projections.

-- ---------------------------------------------------------------------------------------------
-- Markets: SG SGD | HK HKD | AU AUD | MY MYR | TH THB | ID IDR
-- ---------------------------------------------------------------------------------------------

insert into team (id, name, market)
select md5('team-' || m)::uuid, 'Motor & Property Claims ' || m, m
from unnest(array['SG', 'HK', 'AU', 'MY', 'TH', 'ID']) as m
on conflict (id) do nothing;

-- Staff: two handlers and one manager per market, plus one regional (APAC) manager.
with staff(name, role, market) as (
    values ('Daniel Ong', 'HANDLER', 'SG'), ('Farah Ismail', 'HANDLER', 'SG'), ('Grace Teo', 'MANAGER', 'SG'),
           ('Kelvin Ho', 'HANDLER', 'HK'), ('Iris Lau', 'HANDLER', 'HK'), ('Raymond Fung', 'MANAGER', 'HK'),
           ('Sophie Walker', 'HANDLER', 'AU'), ('Ethan Clarke', 'HANDLER', 'AU'), ('Hannah Murphy', 'MANAGER', 'AU'),
           ('Hafiz Rahim', 'HANDLER', 'MY'), ('Tan Mei Ling', 'HANDLER', 'MY'), ('Arjun Pillai', 'MANAGER', 'MY'),
           ('Nattapong Chaiyaporn', 'HANDLER', 'TH'), ('Ploy Siriwan', 'HANDLER', 'TH'), ('Wichai Thongdee', 'MANAGER', 'TH'),
           ('Rizky Pratama', 'HANDLER', 'ID'), ('Ayu Kusuma', 'HANDLER', 'ID'), ('Hendra Gunawan', 'MANAGER', 'ID'),
           ('Catherine Yeo', 'MANAGER', null)
)
insert into staff_member (id, name, role, market, team_id)
select md5('staff-' || name)::uuid, name, role, market,
       case when market is null then null else md5('team-' || market)::uuid end
from staff
on conflict (id) do nothing;

-- Claimants (policyholders): four per market.
with holders(name, market, phone) as (
    values ('Tan Wei Ming', 'SG', '+65 9123 4501'), ('Nur Aisyah binte Rahman', 'SG', '+65 9123 4502'),
           ('Rajesh Kumar', 'SG', '+65 9123 4503'), ('Chloe Lim', 'SG', '+65 9123 4504'),
           ('Chan Tai Man', 'HK', '+852 9123 4501'), ('Wong Ka Yan', 'HK', '+852 9123 4502'),
           ('Leung Chi Wai', 'HK', '+852 9123 4503'), ('Cheung Mei Ling', 'HK', '+852 9123 4504'),
           ('Olivia Bennett', 'AU', '+61 412 345 601'), ('Jack Thompson', 'AU', '+61 412 345 602'),
           ('Priya Nair', 'AU', '+61 412 345 603'), ('Liam O''Connor', 'AU', '+61 412 345 604'),
           ('Ahmad Faizal bin Hassan', 'MY', '+60 12 345 6701'), ('Siti Nurhaliza binti Omar', 'MY', '+60 12 345 6702'),
           ('Lim Chee Keong', 'MY', '+60 12 345 6703'), ('Kavitha Subramaniam', 'MY', '+60 12 345 6704'),
           ('Somchai Jaidee', 'TH', '+66 81 234 5601'), ('Pimchanok Srisuk', 'TH', '+66 81 234 5602'),
           ('Anan Wongsawat', 'TH', '+66 81 234 5603'), ('Kanya Rattanakorn', 'TH', '+66 81 234 5604'),
           ('Budi Santoso', 'ID', '+62 812 3456 701'), ('Siti Rahmawati', 'ID', '+62 812 3456 702'),
           ('Agus Wijaya', 'ID', '+62 812 3456 703'), ('Dewi Lestari', 'ID', '+62 812 3456 704')
)
insert into policy_holder (id, full_name, email, phone, market)
select md5('holder-' || name)::uuid, name,
       lower(regexp_replace(name, '[^A-Za-z]+', '.', 'g')) || '@example.com', phone, market
from holders
on conflict (id) do nothing;

-- Policies: each claimant holds one MOTOR and one PROPERTY policy (48), in force from ~10 months ago
-- for a year (dates relative to the seed date so the demo never goes stale),
-- plus two lapsed policies to demonstrate the "policy not active" rule (50 total).
with limits(market, product, currency, sum_insured, excess, code) as (
    values ('SG', 'MOTOR', 'SGD', 80000, 600, 'MTR'),          ('SG', 'PROPERTY', 'SGD', 1200000, 2000, 'PRP'),
           ('HK', 'MOTOR', 'HKD', 400000, 5000, 'MTR'),        ('HK', 'PROPERTY', 'HKD', 8000000, 20000, 'PRP'),
           ('AU', 'MOTOR', 'AUD', 45000, 800, 'MTR'),          ('AU', 'PROPERTY', 'AUD', 950000, 1500, 'PRP'),
           ('MY', 'MOTOR', 'MYR', 120000, 1000, 'MTR'),        ('MY', 'PROPERTY', 'MYR', 1500000, 2500, 'PRP'),
           ('TH', 'MOTOR', 'THB', 900000, 5000, 'MTR'),        ('TH', 'PROPERTY', 'THB', 12000000, 20000, 'PRP'),
           ('ID', 'MOTOR', 'IDR', 350000000, 1000000, 'MTR'),  ('ID', 'PROPERTY', 'IDR', 5000000000, 5000000, 'PRP')
),
numbered as (
    select h.id as holder_id, h.market,
           row_number() over (partition by h.market order by h.full_name) as n
    from policy_holder h
)
insert into policy (id, policy_number, holder_id, product, market, currency, sum_insured, excess,
                    effective_from, expires_on, status)
select md5('policy-' || p.market || '-' || l.code || '-' || lpad(p.n::text, 4, '0'))::uuid,
       p.market || '-' || l.code || '-' || lpad(p.n::text, 4, '0'),
       p.holder_id, l.product, p.market, l.currency, l.sum_insured, l.excess,
       current_date - 300 + (p.n::int * 14), current_date + 64 + (p.n::int * 14), 'ACTIVE'
from numbered p
join limits l on l.market = p.market
on conflict (id) do nothing;

insert into policy (id, policy_number, holder_id, product, market, currency, sum_insured, excess,
                    effective_from, expires_on, status)
values (md5('policy-SG-MTR-0901')::uuid, 'SG-MTR-0901', md5('holder-Tan Wei Ming')::uuid, 'MOTOR', 'SG', 'SGD',
        60000, 600, current_date - 730, current_date - 366, 'LAPSED'),
       (md5('policy-AU-PRP-0901')::uuid, 'AU-PRP-0901', md5('holder-Olivia Bennett')::uuid, 'PROPERTY', 'AU', 'AUD',
        700000, 1500, current_date - 730, current_date - 366, 'LAPSED')
on conflict (id) do nothing;

-- Demo identities for the dev token issuer: every staff member and every claimant.
insert into dev_user (id, name, role, market, description)
select id, name, role, market,
       case when market is null then 'Regional claims manager (all APAC markets)'
            when role = 'MANAGER' then market || ' claims manager'
            else market || ' motor & property handler' end
from staff_member
on conflict (id) do nothing;

insert into dev_user (id, name, role, market, description)
select id, full_name, 'CLAIMANT', market, market || ' policyholder'
from policy_holder
on conflict (id) do nothing;
