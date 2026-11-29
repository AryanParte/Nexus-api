package dev.nexus;

import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import dev.nexus.contracts.ContractService;
import dev.nexus.registry.RegistryFailure;
import dev.nexus.specification.SpecProfile;
import static org.junit.jupiter.api.Assertions.*;

/** Real HTTP registration plus database-backed evidence validation. */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ContractIntegrationTest {
 static String line,binding,contract;
 static final String BUILD="a".repeat(64),IMAGE="sha256:"+"b".repeat(64),CONFIG="c".repeat(64);
 static final String PACT="{\"consumer\":{\"name\":\"contract-test\"},\"provider\":{\"name\":\"OrdersProvider\"},\"metadata\":{\"pactSpecification\":{\"version\":\"3.0.0\"}},\"interactions\":[{\"description\":\"reads order\",\"request\":{\"method\":\"GET\",\"path\":\"/orders/42\"},\"response\":{\"status\":200}}]}";
 @BeforeAll static void start()throws Exception{
  RegistryIntegrationTest.DB.start();RegistryIntegrationTest.boot();
  var api=RegistryIntegrationTest.id(RegistryIntegrationTest.call("POST","/apis",Map.of("name","contract-orders","description","","owner","platform"),201));
  line=RegistryIntegrationTest.id(RegistryIntegrationTest.call("POST","/apis/"+api+"/lines",Map.of("name","v1"),201));
  var consumer=RegistryIntegrationTest.id(RegistryIntegrationTest.call("POST","/consumers",Map.of("name","contract-test","owner","finance"),201));
  binding=RegistryIntegrationTest.id(RegistryIntegrationTest.call("POST","/bindings",Map.of("consumerId",consumer,"lineId",line),201));
 }
 @AfterAll static void stop(){RegistryIntegrationTest.stop();}
 static ContractService service(){return RegistryIntegrationTest.app.getBean(ContractService.class);}
 static String evidence(String status)throws Exception{
  return SpecProfile.JSON.writeValueAsString(Map.of("providerName","OrdersProvider","kind","local-pact-verification","pactVersion","4.6.15","providerIdentity",IMAGE+"@"+CONFIG,"contracts",List.of(Map.of("consumer","contract-test","sha256",SpecProfile.sha256(PACT.getBytes(java.nio.charset.StandardCharsets.UTF_8)),"interactions",1)),"expectedInteractions",1,"executedInteractions",1,"passedInteractions",status.equals("PASS")?1:0,"status",status,"outcomes",List.of(Map.of("consumer","contract-test","interaction","reads order","status",status))));
 }
 @Test @Order(1) void registersExactImmutableContractAndBuildIdentity()throws Exception{
  var body=Map.of("bindingId",binding,"consumerBuild",BUILD,"pact",PACT);
  contract=RegistryIntegrationTest.id(RegistryIntegrationTest.call("POST","/contracts",body,201));
  assertEquals(contract,RegistryIntegrationTest.id(RegistryIntegrationTest.call("POST","/contracts",body,201)));
  assertEquals(PACT,RegistryIntegrationTest.call("GET","/contracts/"+contract+"/content",null,200).body());
  RegistryIntegrationTest.call("POST","/contracts",Map.of("bindingId",binding,"consumerBuild",BUILD,"pact",PACT+" "),409);
  assertThrows(org.springframework.dao.DataAccessException.class,()->RegistryIntegrationTest.app.getBean(JdbcTemplate.class).update("DELETE FROM consumer_contract WHERE id=?",UUID.fromString(contract)));
 }
 @Test @Order(2) void rejectsEmptyWrongConsumerAndMalformedContracts()throws Exception{
  for(var pact:List.of("{bad",PACT.replace("3.0.0","4.0.0"),PACT.replace("contract-test","other"),PACT.replace("\"interactions\":[{","\"interactions\":[],\"unused\":[{"))){RegistryIntegrationTest.call("POST","/contracts",Map.of("bindingId",binding,"consumerBuild","d".repeat(64),"pact",pact),422);}
 }
 @Test @Order(3) void storesPassAndFailButNeverReleaseAuthorization()throws Exception{
  for(var state:List.of("PASS","FAIL")){
   var result=service().verify(UUID.fromString(line),List.of(UUID.fromString(contract)),IMAGE,CONFIG,evidence(state));
   var saved=SpecProfile.JSON.readTree(service().verification((UUID)result.get("id")));
   assertEquals(state,saved.path("status").asText());assertFalse(saved.path("releaseAuthorized").asBoolean());assertEquals("LOCAL_RUNNER_ATTESTATION",saved.path("evidenceTrust").asText());
   assertEquals(BUILD,saved.path("selectedContracts").get(0).path("consumerBuild").asText());
  }
 }
 @Test @Order(4) void rejectsTamperedHashesIdentityCountsAndOutcomes()throws Exception{
  String good=evidence("PASS");
  for(String bad:List.of(good.replace(IMAGE,"sha256:"+"f".repeat(64)),good.replace(SpecProfile.sha256(PACT.getBytes(java.nio.charset.StandardCharsets.UTF_8)),"0".repeat(64)),good.replace("\"executedInteractions\":1","\"executedInteractions\":0"),good.replace("reads order","unknown interaction"),good.replace("\"passedInteractions\":1","\"passedInteractions\":0"))){assertThrows(RegistryFailure.class,()->service().verify(UUID.fromString(line),List.of(UUID.fromString(contract)),IMAGE,CONFIG,bad));}
  assertThrows(RegistryFailure.class,()->service().verify(UUID.fromString(line),List.of(UUID.fromString(contract),UUID.fromString(contract)),IMAGE,CONFIG,good));
  RegistryIntegrationTest.call("POST","/verifications",Map.of("lineId",line,"contractIds",List.of(),"providerImageId",IMAGE,"configurationHash",CONFIG,"evidence",good),400);
 }
 @Test @Order(5) void survivesRestartAndRetainsBindingRevision()throws Exception{
  var before=service().verifications(UUID.fromString(line),100,0);assertEquals(2,before.size());
  RegistryIntegrationTest.app.close();RegistryIntegrationTest.boot();
  assertEquals(PACT,new String(service().content(UUID.fromString(contract)),java.nio.charset.StandardCharsets.UTF_8));assertEquals(2,service().verifications(UUID.fromString(line),100,0).size());
  assertEquals(1,RegistryIntegrationTest.JSON.readTree(RegistryIntegrationTest.call("GET","/bindings/"+binding,null,200).body()).path("revision").asInt());
 }
}
