package com.example.cps;

import com.example.cps.ApiModels.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;

@Service
public class PartyService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public PartyService(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @Transactional
    public PartyResponse create(CreatePartyRequest req) {
        String type = normalizeType(req.partyType());
        UUID id = UuidV7.next();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbc.update("insert into customer.party(id,party_type,status,created_at,updated_at) values (?,?, 'CANDIDATE',?,?)", id, type, now, now);
        applyAttributes(id, req.attributes(), now);
        rebuildProjection(id, now);
        addOutbox(id, "party.created", mapper.createObjectNode().put("partyId", id.toString()).put("status", "CANDIDATE"));
        return get(id);
    }

    @Transactional
    public PartyResponse createFromPolicy(UUID requestId, UUID policyId, String relationType, CreatePartyRequest req) {
        List<UUID> existing = jdbc.query("select party_id from customer.integration_request where request_id=?", (rs,n)->(UUID)rs.getObject(1), requestId);
        if (!existing.isEmpty()) return get(existing.get(0));
        PartyResponse party = create(req);
        jdbc.update("insert into customer.integration_request(request_id,party_id,source_system) values (?,?,'POLICY')", requestId, party.partyId());
        ObjectNode resolved = mapper.createObjectNode()
                .put("requestId", requestId.toString()).put("policyId", policyId.toString())
                .put("relationType", relationType).put("partyId", party.partyId().toString())
                .put("status", party.status()).put("occurredAt", java.time.Instant.now().toString());
        addOutbox(party.partyId(), "party.resolved", resolved);
        return party;
    }

    public PartyResponse get(UUID id) {
        return jdbc.queryForObject("select party_id,party_type,status,version,profile::text,updated_at from customer.party_profile_projection where party_id=?",
                (rs, n) -> new PartyResponse((UUID) rs.getObject(1), rs.getString(2), rs.getString(3), rs.getLong(4), read(rs.getString(5)), rs.getObject(6, OffsetDateTime.class)), id);
    }

    public List<AttributeVersion> history(UUID id) {
        return jdbc.query("select id,attribute_key,value::text,source,confidence,valid_from,valid_to from customer.party_attribute where party_id=? order by attribute_key,valid_from desc",
                (rs, n) -> new AttributeVersion((UUID) rs.getObject(1), rs.getString(2), read(rs.getString(3)), rs.getString(4), rs.getBigDecimal(5), rs.getObject(6, OffsetDateTime.class), rs.getObject(7, OffsetDateTime.class)), id);
    }

    @Transactional
    public PartyResponse update(UUID id, UpdateAttributesRequest req) {
        assertMutable(id);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        applyAttributes(id, req.attributes(), now);
        touch(id, now);
        rebuildProjection(id, now);
        addOutbox(id, "party.attributes.changed", mapper.createObjectNode().put("partyId", id.toString()));
        return get(id);
    }

    @Transactional
    public PartyResponse activate(UUID id) {
        assertMutable(id);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbc.update("update customer.party set status='ACTIVE',updated_at=? where id=?", now, id);
        rebuildProjection(id, now);
        addOutbox(id, "party.activated", mapper.createObjectNode().put("partyId", id.toString()));
        return get(id);
    }

    @Transactional
    public PartyResponse merge(UUID source, MergeRequest req) {
        if (source.equals(req.targetPartyId())) throw new IllegalArgumentException("source and target must differ");
        assertMutable(source);
        get(req.targetPartyId());
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbc.update("update customer.party set status='MERGED',merged_into=?,updated_at=? where id=?", req.targetPartyId(), now, source);
        rebuildProjection(source, now);
        ObjectNode p = mapper.createObjectNode().put("sourcePartyId", source.toString()).put("targetPartyId", req.targetPartyId().toString()).put("reason", Objects.toString(req.reason(), ""));
        addOutbox(source, "party.merged", p);
        return get(source);
    }

    @Transactional
    public PartyResponse anonymize(UUID id, AnonymizeRequest req) {
        assertMutable(id);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Integer count = jdbc.queryForObject("select count(*) from party_attribute where party_id=? and valid_to is null", Integer.class, id);
        jdbc.update("insert into customer.anonymized_history(id,party_id,reason,attribute_count,anonymized_at) values (?,?,?,?,?)", UuidV7.next(), id, Objects.toString(req.reason(), "unspecified"), count, now);
        jdbc.update("update customer.party_attribute set valid_to=? where party_id=? and valid_to is null", now, id);
        jdbc.update("update customer.party set status='ANONYMIZED',updated_at=? where id=?", now, id);
        rebuildProjection(id, now);
        addOutbox(id, "party.anonymized", mapper.createObjectNode().put("partyId", id.toString()));
        return get(id);
    }

    private void applyAttributes(UUID id, Map<String, AttributeInput> attrs, OffsetDateTime now) {
        if (attrs == null) return;
        attrs.forEach((key, a) -> {
            if (key == null || key.isBlank() || a == null || a.value() == null)
                throw new IllegalArgumentException("attribute key/value required");
            jdbc.update("update customer.party_attribute set valid_to=? where party_id=? and attribute_key=? and valid_to is null", now, id, key);
            jdbc.update("insert into customer.party_attribute(id,party_id,attribute_key,value,valid_from,source,confidence) values (?,?,?,cast(? as jsonb),?,?,?)",
                    UuidV7.next(), id, key, a.value().toString(), now, Objects.requireNonNullElse(a.source(), "API"), a.confidence());
        });
    }

    private void rebuildProjection(UUID id, OffsetDateTime now) {
        Map<String, Object> party = jdbc.queryForMap("select party_type,status from customer.party where id=?", id);
        ObjectNode profile = mapper.createObjectNode();
        jdbc.query("select attribute_key,value::text from customer.party_attribute where party_id=? and valid_to is null order by attribute_key", rs -> {
            profile.set(rs.getString(1), read(rs.getString(2)));
        }, id);
        jdbc.update("insert into customer.party_profile_projection(party_id,party_type,status,profile,version,updated_at) values (?,?,?,cast(? as jsonb),1,?) on conflict(party_id) do update set party_type=excluded.party_type,status=excluded.status,profile=excluded.profile,version=party_profile_projection.version+1,updated_at=excluded.updated_at",
                id, party.get("party_type"), party.get("status"), profile.toString(), now);
    }

    private void addOutbox(UUID id, String type, JsonNode payload) {
        jdbc.update("insert into customer.outbox_event(id,aggregate_id,event_type,payload) values (?,?,?,cast(? as jsonb))", UuidV7.next(), id, type, payload.toString());
    }

    private void touch(UUID id, OffsetDateTime now) {
        int n = jdbc.update("update customer.party set updated_at=? where id=?", now, id);
        if (n == 0) throw new NoSuchElementException("Party not found: " + id);
    }

    private void assertMutable(UUID id) {
        String s = jdbc.queryForObject("select status from customer.party where id=?", String.class, id);
        if (Set.of("MERGED", "SUPERSEDED", "ANONYMIZED").contains(s))
            throw new IllegalStateException("Party is immutable in status " + s);
    }

    private String normalizeType(String t) {
        if (t == null) throw new IllegalArgumentException("partyType required");
        t = t.toUpperCase(Locale.ROOT);
        if (!Set.of("PERSON", "LEGAL_ENTITY").contains(t))
            throw new IllegalArgumentException("partyType must be PERSON or LEGAL_ENTITY");
        return t;
    }

    private JsonNode read(String s) {
        try {
            return mapper.readTree(s);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
