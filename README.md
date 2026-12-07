# Customer Profile Service — PoC v0.1

Standalone CPS implementation based on ADR-0003. It deliberately does **not** integrate with Policy/NATS yet; that is the next iteration.

## Implemented

- `PARTY` with UUIDv7 and lifecycle: `CANDIDATE -> ACTIVE -> MERGED / ANONYMIZED`.
- `PERSON` and `LEGAL_ENTITY`.
- Append-only attributes: changing an attribute closes the active version (`valid_to`) and inserts a new one.
- Current profile read projection (`party_profile_projection`).
- Attribute history.
- Merge marker (`merged_into`).
- DELETE semantics = anonymization, not physical deletion.
- `anonymized_history` contains only operation metadata, not PII.
- Transactional `outbox_event` is already present for the next NATS iteration. No publisher is enabled yet.

The projection is rebuilt **inside the local CPS transaction** in this PoC. This is intentional for the first runnable iteration. NATS is reserved for inter-system integration in the next step.

## Run

```bash
docker compose up --build
```

CPS: `http://localhost:8090`, PostgreSQL: `localhost:5434` (`cps/cps`).

### Create PERSON

```bash
curl -s -X POST http://localhost:8090/api/parties \
  -H 'Content-Type: application/json' \
  -d '{
    "partyType":"PERSON",
    "attributes":{
      "fullName":{"value":"Иванов Иван Иванович","source":"POLICY","confidence":1.0},
      "birthDate":{"value":"1988-04-17","source":"POLICY","confidence":1.0},
      "phone":{"value":"+79990000000","source":"POLICY","confidence":0.9},
      "document":{"value":{"type":"PASSPORT_RF","series":"4510","number":"123456"},"source":"POLICY","confidence":1.0}
    }
  }'
```

Response contains a time-ordered UUIDv7 `partyId` and status `CANDIDATE`.

### Read projection

```bash
curl -s http://localhost:8090/api/parties/<UUID>
```

### Change attributes (append-only)

```bash
curl -s -X PATCH http://localhost:8090/api/parties/<UUID>/attributes \
  -H 'Content-Type: application/json' \
  -d '{"attributes":{"phone":{"value":"+79991112233","source":"CPS_UI","confidence":1.0}}}'
```

### Attribute timeline

```bash
curl -s http://localhost:8090/api/parties/<UUID>/attributes/history
```

### Activate

```bash
curl -s -X POST http://localhost:8090/api/parties/<UUID>/activate
```

### Create LEGAL_ENTITY

Use `partyType=LEGAL_ENTITY` and attributes such as `name`, `inn`, `kpp`, `ogrn`.

### Merge

```bash
curl -s -X POST http://localhost:8090/api/parties/<SOURCE_UUID>/merge \
  -H 'Content-Type: application/json' \
  -d '{"targetPartyId":"<TARGET_UUID>","reason":"duplicate"}'
```

### Anonymize

```bash
curl -s -X DELETE http://localhost:8090/api/parties/<UUID> \
  -H 'Content-Type: application/json' \
  -d '{"reason":"subject request"}'
```

## Database model

```text
party
  id UUIDv7
  party_type
  status
  merged_into

party_attribute
  id UUIDv7
  party_id
  attribute_key
  value jsonb
  valid_from / valid_to
  source / confidence

party_profile_projection
  party_id
  profile jsonb
  version

anonymized_history
  operation metadata only

outbox_event
  reserved for reliable NATS publication
```

## Next iteration

Policy Write Service should not be changed in this project. Next we can define NATS commands/replies and add `EXTERNAL` relations only after this CPS is proven runnable.

## NATS Policy integration
CPS consumes `cps.party.create.requested` from JetStream `CUSTOMER_PROFILE_INTEGRATION`. Creation is idempotent by `requestId` via `customer.integration_request`. The resulting UUIDv7 is published through CPS outbox as `cps.party.resolved`.

For an existing database apply `src/main/resources/db/migration/V2__nats_integration.sql` manually when Flyway is disabled.
