package com.example.cps;
import io.nats.client.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
@Component
class CpsOutboxPublisher {
 private final JdbcTemplate db; private final JetStream js;
 CpsOutboxPublisher(JdbcTemplate d,JetStream j){db=d;js=j;}
 @Scheduled(fixedDelayString="${app.outbox.poll-ms:250}") void publish(){
   var rows=db.queryForList("select id,payload::text payload from customer.outbox_event where published_at is null and event_type='party.resolved' order by created_at limit 50");
   for(var r:rows)try{String id=r.get("id").toString();js.publish(NatsConfig.RESOLVED,r.get("payload").toString().getBytes(StandardCharsets.UTF_8),PublishOptions.builder().messageId(id).build());db.update("update customer.outbox_event set published_at=now() where id=?::uuid",id);}catch(Exception ignored){}
 }
}
