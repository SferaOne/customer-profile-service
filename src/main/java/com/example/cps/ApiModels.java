package com.example.cps;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

public final class ApiModels {
    private ApiModels() {
    }

    public record AttributeInput(JsonNode value, String source, BigDecimal confidence) {
    }

    public record CreatePartyRequest(String partyType, Map<String, AttributeInput> attributes) {
    }

    public record UpdateAttributesRequest(Map<String, AttributeInput> attributes) {
    }

    public record MergeRequest(UUID targetPartyId, String reason) {
    }

    public record AnonymizeRequest(String reason) {
    }

    public record PartyResponse(UUID partyId, String partyType, String status, long version,
                                JsonNode profile, OffsetDateTime updatedAt) {
    }

    public record AttributeVersion(UUID id, String key, JsonNode value, String source,
                                   BigDecimal confidence, OffsetDateTime validFrom, OffsetDateTime validTo) {
    }
}
