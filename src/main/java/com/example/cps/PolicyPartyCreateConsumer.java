package com.example.cps;

import com.example.cps.ApiModels.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.nats.client.*;
import io.nats.client.api.*;
import jakarta.annotation.*;
import org.slf4j.*;
import org.springframework.stereotype.Component;

import java.time.*;
import java.util.*;

@Component
class PolicyPartyCreateConsumer {
    private static final Logger log = LoggerFactory.getLogger(PolicyPartyCreateConsumer.class);

    record Request(UUID requestId, UUID policyId, String relationType, String partyType,
                   Map<String, AttributeInput> attributes, Instant occurredAt) {
    }

    private final Connection nats;
    private final ObjectMapper json;
    private final PartyService parties;
    private JetStreamSubscription sub;
    private Thread worker;

    PolicyPartyCreateConsumer(Connection n, ObjectMapper j, PartyService p) {
        nats = n;
        json = j;
        parties = p;
    }

    @PostConstruct
    void start() throws Exception {
        NatsConfig.ensure(nats);
        var cc = ConsumerConfiguration.builder().durable("cps-policy-create-v1").ackPolicy(AckPolicy.Explicit).build();
        sub = nats.jetStream().subscribe(NatsConfig.CREATE, PushSubscribeOptions.builder().durable("cps-policy-create-v1").configuration(cc).build());
        worker = Thread.ofVirtual().start(() -> {
            while (!Thread.currentThread().isInterrupted()) try {
                var m = sub.nextMessage(Duration.ofSeconds(1));
                if (m == null) continue;
                var r = json.readValue(m.getData(), Request.class);
                parties.createFromPolicy(r.requestId(), r.policyId(), r.relationType(), new CreatePartyRequest(r.partyType(), r.attributes()));
                m.ack();
            } catch (Exception e) {
                log.error("Failed to process JetStream message", e);
            }
        });
    }

    @PreDestroy
    void stop() {
        if (worker != null) worker.interrupt();
    }
}
