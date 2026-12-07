package com.example.cps;
import io.nats.client.*;
import io.nats.client.api.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import java.io.IOException;
import java.time.Duration;
@Configuration
class NatsConfig {
 static final String STREAM="CUSTOMER_PROFILE_INTEGRATION";
 static final String CREATE="cps.party.create.requested";
 static final String RESOLVED="cps.party.resolved";
 @Bean(destroyMethod="close") Connection nats(@Value("${app.nats.url}") String url) throws IOException,InterruptedException{return Nats.connect(url);}
 @Bean JetStream jetStream(Connection c) throws Exception {ensure(c);return c.jetStream();}
 static void ensure(Connection c) throws Exception {
   var m=c.jetStreamManagement();
   try{m.getStreamInfo(STREAM);}catch(Exception e){try{m.addStream(StreamConfiguration.builder().name(STREAM).subjects(CREATE,RESOLVED).storageType(StorageType.File).retentionPolicy(RetentionPolicy.Limits).maxAge(Duration.ofDays(7)).build());}catch(Exception ignored){}}
 }
}
