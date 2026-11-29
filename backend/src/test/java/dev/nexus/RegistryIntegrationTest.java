package dev.nexus;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class RegistryIntegrationTest {
 static final PostgreSQLContainer DB=new PostgreSQLContainer(DockerImageName.parse("postgres@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73").asCompatibleSubstituteFor("postgres"));
 static ConfigurableApplicationContext app; static String base,api,line,revision,binding;
 static final JsonMapper JSON=JsonMapper.builder().build();
 static final HttpClient HTTP=HttpClient.newHttpClient();
 static final String SPEC="{\"openapi\":\"3.0.3\",\"info\":{\"title\":\"Orders\",\"version\":\"1.0.0\"},\"paths\":{\"/orders\":{\"get\":{\"responses\":{\"200\":{\"description\":\"OK\"}}}}}}";
 @BeforeAll static void start(){DB.start();boot();}
 static void boot(){app=new SpringApplicationBuilder(NexusApplication.class).run("--server.port=0","--nexus.database.url="+DB.getJdbcUrl(),"--nexus.database.user="+DB.getUsername(),"--nexus.database.password="+DB.getPassword(),"--NEXUS_OASDIFF_PATH="+Path.of("../work/toolchains/oasdiff/oasdiff").toAbsolutePath());base="http://127.0.0.1:"+((ServletWebServerApplicationContext)app).getWebServer().getPort();}
 @AfterAll static void stop(){if(app!=null)app.close();DB.stop();}
 static HttpResponse<String> call(String method,String path,Object body,int status)throws Exception{
  var b=HttpRequest.newBuilder(URI.create(base+"/api/v1"+path)).timeout(java.time.Duration.ofSeconds(60)).header("X-Nexus-Request","1").header("Content-Type","application/json");
  var r=HTTP.send(b.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body))).build(),HttpResponse.BodyHandlers.ofString());assertEquals(status,r.statusCode(),r.body());return r;
 }
 static String id(HttpResponse<String> r){return JSON.readTree(r.body()).path("id").asText();}
 @Test @Order(1) void registerAndRetrieveExactImmutableBytes()throws Exception{
  api=id(call("POST","/apis",Map.of("name","orders","description","Order service","owner","platform"),201));
  line=id(call("POST","/apis/"+api+"/lines",Map.of("name","v1"),201));
  revision=id(call("POST","/lines/"+line+"/revisions",Map.of("label","1.0.0","specification",SPEC),201));
  assertEquals(SPEC,call("GET","/revisions/"+revision+"/content",null,200).body());
  var meta=JSON.readTree(call("GET","/revisions/"+revision,null,200).body());
  assertEquals(dev.nexus.specification.SpecProfile.sha256(SPEC.getBytes(java.nio.charset.StandardCharsets.UTF_8)),meta.path("sha256").asText());
  assertEquals(revision,id(call("POST","/lines/"+line+"/revisions",Map.of("label","1.0.0","specification",SPEC),200)));
  call("POST","/lines/"+line+"/revisions",Map.of("label","1.0.0","specification",SPEC.replace("Orders","Changed")),409);
  call("PUT","/revisions/"+revision,Map.of("specification","changed"),405);
  assertThrows(org.springframework.dao.DataAccessException.class,()->app.getBean(JdbcTemplate.class).update("UPDATE spec_revision SET label='changed' WHERE id=?",UUID.fromString(revision)));
 }
 @Test @Order(2) void rejectsInvalidAndUnsupportedSpecifications()throws Exception{
  for(String spec:List.of("{bad",SPEC.replace("3.0.3","3.1.0"),"{\"openapi\":\"3.0.3\",\"info\":{},\"paths\":{}}",SPEC.replace("{\"description\":\"OK\"}","{\"$ref\":\"http://127.0.0.1:1/private\"}"))){call("POST","/lines/"+line+"/revisions",Map.of("label","invalid","specification",spec),422);}
  assertEquals(1,JSON.readTree(call("GET","/lines/"+line+"/revisions",null,200).body()).size());
 }
 @Test @Order(3) void duplicatesPaginationAndOptimisticConflicts()throws Exception{
  call("POST","/apis",Map.of("name","orders","description","duplicate","owner","platform"),409);
  call("GET","/apis?limit=101",null,400);call("GET","/apis?offset=-1",null,400);
  call("GET","/apis/"+UUID.randomUUID(),null,404);
  call("PATCH","/apis/"+api,Map.of("description","updated","owner","team","expectedRevision",0),200);
  call("PATCH","/apis/"+api,Map.of("description","stale","owner","team","expectedRevision",0),409);
  call("POST","/apis/"+UUID.randomUUID()+"/lines",Map.of("name","v1"),404);
 }
 @Test @Order(4) void migratingBindingsRemainRegisteredAndCannotRetireWithoutVerification()throws Exception{
  var consumer=id(call("POST","/consumers",Map.of("name","invoice","owner","finance"),201));
  binding=id(call("POST","/bindings",Map.of("consumerId",consumer,"lineId",line),201));
  call("POST","/bindings",Map.of("consumerId",consumer,"lineId",line),409);
  call("PATCH","/bindings/"+binding+"/status",Map.of("status","MIGRATING","expectedRevision",0),200);
  call("PATCH","/bindings/"+binding+"/status",Map.of("status","MIGRATING","expectedRevision",0),409);
  call("PATCH","/bindings/"+binding+"/status",Map.of("status","RETIRED","expectedRevision",1),409);
  assertEquals("MIGRATING",JSON.readTree(call("GET","/lines/"+line+"/bindings",null,200).body()).get(0).path("status").asText());
 }
 @Test @Order(5) void concurrentUpdatesAllowExactlyOneWriter()throws Exception{
  call("PATCH","/apis/"+api,Map.of("description","missing version","owner","team"),400);
  var body=JSON.writeValueAsString(Map.of("description","concurrent","owner","team","expectedRevision",1));
  var request=HttpRequest.newBuilder(URI.create(base+"/api/v1/apis/"+api)).header("X-Nexus-Request","1").header("Content-Type","application/json").method("PATCH",HttpRequest.BodyPublishers.ofString(body)).build();
  var first=HTTP.sendAsync(request,HttpResponse.BodyHandlers.ofString());
  var second=HTTP.sendAsync(request,HttpResponse.BodyHandlers.ofString());
  var statuses=new ArrayList<>(List.of(first.get().statusCode(),second.get().statusCode()));Collections.sort(statuses);assertEquals(List.of(200,409),statuses);
 }
 @Test @Order(6) void missingValidatorCannotRegisterValidDocument(){
  var missing=new dev.nexus.registry.SpecificationValidator("/does-not-exist/nexus-validator");
  var failure=assertThrows(dev.nexus.registry.RegistryFailure.class,()->missing.validate(SPEC.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
  assertEquals(503,failure.status);assertEquals("VALIDATOR_UNAVAILABLE",failure.code);
 }
 @Test @Order(7) void historySurvivesApplicationRestart()throws Exception{
  app.close();boot();assertEquals(SPEC,call("GET","/revisions/"+revision+"/content",null,200).body());
  assertEquals(binding,id(call("GET","/bindings/"+binding,null,200)));
  assertTrue(app.getBean(JdbcTemplate.class).queryForObject("SELECT count(*) FROM registry_event",Integer.class)>=6);
 }
}
