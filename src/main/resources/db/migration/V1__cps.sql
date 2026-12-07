CREATE TABLE party (
    id UUID PRIMARY KEY,
    party_type VARCHAR(32) NOT NULL CHECK (party_type IN ('PERSON','LEGAL_ENTITY')),
    status VARCHAR(32) NOT NULL CHECK (status IN ('CANDIDATE','ACTIVE','MERGED','SUPERSEDED','ANONYMIZED')),
    merged_into UUID NULL REFERENCES party(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE party_attribute (
    id UUID PRIMARY KEY,
    party_id UUID NOT NULL REFERENCES party(id),
    attribute_key VARCHAR(128) NOT NULL,
    value JSONB NOT NULL,
    valid_from TIMESTAMPTZ NOT NULL,
    valid_to TIMESTAMPTZ NULL,
    source VARCHAR(128) NOT NULL,
    confidence NUMERIC(5,4) NULL CHECK (confidence IS NULL OR (confidence >= 0 AND confidence <= 1)),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_party_attribute_active
    ON party_attribute(party_id, attribute_key) WHERE valid_to IS NULL;
CREATE INDEX ix_party_attribute_timeline ON party_attribute(party_id, attribute_key, valid_from DESC);

CREATE TABLE party_profile_projection (
    party_id UUID PRIMARY KEY REFERENCES party(id),
    party_type VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    profile JSONB NOT NULL,
    version BIGINT NOT NULL DEFAULT 1,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE anonymized_history (
    id UUID PRIMARY KEY,
    party_id UUID NOT NULL,
    reason VARCHAR(512) NOT NULL,
    attribute_count INTEGER NOT NULL,
    anonymized_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Reserved for the next iteration: reliable CPS -> NATS publication.
CREATE TABLE outbox_event (
    id UUID PRIMARY KEY,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(128) NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ NULL
);
CREATE INDEX ix_outbox_unpublished ON outbox_event(created_at) WHERE published_at IS NULL;
