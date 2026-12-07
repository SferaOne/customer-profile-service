create table if not exists customer.integration_request(
    request_id uuid primary key,
    party_id uuid not null references customer.party(id),
    source_system varchar(100) not null,
    created_at timestamptz not null default now()
);
