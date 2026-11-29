package dev.nexus.contracts;

import dev.nexus.registry.RegistryFailure;
import dev.nexus.specification.SpecProfile;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ContractService {
 private final JdbcTemplate db; private final TransactionTemplate tx;
 public ContractService(JdbcTemplate db,org.springframework.transaction.PlatformTransactionManager manager){this.db=db;tx=new TransactionTemplate(manager);}
 private RegistryFailure invalid(String message){return new RegistryFailure(422,"INVALID_CONTRACT_EVIDENCE",message);}
 private JsonNode parse(String text){try{return SpecProfile.JSON.readTree(text);}catch(Exception e){throw invalid("Expected bounded JSON without duplicate keys.");}}
 private Map<String,Object> one(String sql,Object... args){var rows=db.queryForList(sql,args);if(rows.isEmpty())throw new RegistryFailure(404,"NOT_FOUND","Contract resource does not exist.");return rows.getFirst();}
 private static final String METADATA="id,binding_id,consumer_build,provider_name,consumer_name,sha256,interaction_count,created_at";
 public Map<String,Object> register(UUID bindingId,String build,String pact){
  byte[] bytes=pact.getBytes(StandardCharsets.UTF_8);if(bytes.length>1048576)throw new RegistryFailure(413,"PAYLOAD_TOO_LARGE","Contract exceeds 1 MiB.");
  JsonNode doc=parse(pact);var interactions=doc.path("interactions");
  if(!doc.path("metadata").path("pactSpecification").path("version").asText().equals("3.0.0")||!interactions.isArray()||interactions.isEmpty()||interactions.size()>100||doc.has("messages")||doc.has("plugins"))throw invalid("Only nonempty Pact V3 HTTP contracts with up to 100 interactions are supported.");
  String provider=doc.path("provider").path("name").asText();if(provider.isBlank()||provider.length()>120)throw invalid("Provider name is required and bounded.");
  Set<String> descriptions=new HashSet<>();for(var interaction:interactions){
   String description=interaction.path("description").asText();String path=interaction.path("request").path("path").asText();
   if(description.isBlank()||description.length()>500||!descriptions.add(description)||!path.startsWith("/")||path.startsWith("//")||!Set.of("GET","POST","PUT","PATCH","DELETE","HEAD","OPTIONS").contains(interaction.path("request").path("method").asText().toUpperCase(Locale.ROOT))||(!interaction.path("response").path("status").isIntegralNumber()||interaction.path("response").path("status").asInt()<100||interaction.path("response").path("status").asInt()>599))throw invalid("Each HTTP interaction requires a unique description, relative path, method, and response status.");
  }
  String hash=SpecProfile.sha256(bytes);
  return tx.execute(s->{var binding=one("SELECT b.*,c.name AS consumer_name FROM consumer_binding b JOIN consumer c ON c.id=b.consumer_id WHERE b.id=? FOR UPDATE OF b",bindingId);
   if(binding.get("status").equals("RETIRED"))throw invalid("Retired bindings cannot register contracts.");
   String consumer=doc.path("consumer").path("name").asText();if(!consumer.equals(binding.get("consumer_name")))throw invalid("Pact consumer must match the registered binding consumer.");
   var existing=db.queryForList("SELECT "+METADATA+" FROM consumer_contract WHERE binding_id=? AND consumer_build=?",bindingId,build);
   if(!existing.isEmpty()){if(existing.getFirst().get("sha256").equals(hash))return existing.getFirst();throw new RegistryFailure(409,"BUILD_CONFLICT","A consumer build cannot change its contract.");}
   UUID id=UUID.randomUUID();db.update("INSERT INTO consumer_contract(id,binding_id,consumer_build,provider_name,consumer_name,content,sha256,interaction_count) VALUES (?,?,?,?,?,?,?,?)",id,bindingId,build,provider,consumer,bytes,hash,interactions.size());
   db.update("UPDATE consumer_binding SET revision=revision+1 WHERE id=?",bindingId);
   return get(id);
  });
 }
 public Map<String,Object> get(UUID id){return one("SELECT "+METADATA+" FROM consumer_contract WHERE id=?",id);}
 public byte[] content(UUID id){return (byte[])one("SELECT content FROM consumer_contract WHERE id=?",id).get("content");}
 public List<Map<String,Object>> contracts(UUID binding,int limit,int offset){bounds(limit,offset);one("SELECT id FROM consumer_binding WHERE id=?",binding);return db.queryForList("SELECT "+METADATA+" FROM consumer_contract WHERE binding_id=? ORDER BY created_at,id LIMIT ? OFFSET ?",binding,limit,offset);}
 private void bounds(int limit,int offset){if(limit<1||limit>100||offset<0||offset>10000)throw new RegistryFailure(400,"INVALID_PAGE","limit must be 1–100 and offset 0–10000.");}
 public Map<String,Object> verify(UUID line,List<UUID> ids,String image,String config,String evidence){
  if(new HashSet<>(ids).size()!=ids.size())throw invalid("Contract selection contains duplicates.");
  JsonNode nativeReport=parse(evidence);
  if(!nativeReport.path("kind").asText().equals("local-pact-verification")||!nativeReport.path("pactVersion").asText().equals("4.6.15")||!nativeReport.path("providerIdentity").asText().equals(image+"@"+config))throw invalid("Verifier version or provider identity does not match.");
  if(!nativeReport.path("contracts").isArray()||nativeReport.path("contracts").size()!=ids.size())throw invalid("Evidence must enumerate exactly the selected contract inventory.");
  return tx.execute(s->{
   one("SELECT id FROM api_line WHERE id=?",line);
   Map<String,JsonNode> inventory=new TreeMap<>();for(var entry:nativeReport.path("contracts")){if(inventory.put(entry.path("consumer").asText(),entry)!=null)throw invalid("Duplicate inventory consumer.");}
   Set<String> expected=new HashSet<>();List<Map<String,Object>> selected=new ArrayList<>();String provider=null;
   for(UUID id:ids){var row=one("SELECT c.*,b.line_id,b.status AS binding_status,b.revision AS binding_revision FROM consumer_contract c JOIN consumer_binding b ON b.id=c.binding_id WHERE c.id=? FOR SHARE OF b",id);
    if(!row.get("line_id").equals(line)||row.get("binding_status").equals("RETIRED"))throw invalid("Selection must belong to protected bindings on the selected line.");
    if(provider!=null&&!provider.equals(row.get("provider_name")))throw invalid("Selection contains different providers.");provider=(String)row.get("provider_name");
    String consumer=(String)row.get("consumer_name");var entry=inventory.remove(consumer);
    if(entry==null||!entry.path("sha256").asText().equals(row.get("sha256"))||entry.path("interactions").asInt(-1)!=((Number)row.get("interaction_count")).intValue())throw invalid("Inventory hashes/counts do not match exact selected contracts.");
    for(var interaction:parse(new String((byte[])row.get("content"),StandardCharsets.UTF_8)).path("interactions"))expected.add(consumer+"\n"+interaction.path("description").asText());
    selected.add(Map.of("contractId",id,"sha256",row.get("sha256"),"consumerBuild",row.get("consumer_build"),"bindingId",row.get("binding_id"),"bindingRevision",row.get("binding_revision"),"bindingStatus",row.get("binding_status")));
   }
   if(!nativeReport.path("providerName").asText().equals(provider))throw invalid("Verifier provider name does not match selected contracts.");
   if(!inventory.isEmpty())throw invalid("Unselected contracts appear in evidence.");
   var outcomes=nativeReport.path("outcomes");Set<String> seen=new HashSet<>();int passed=0;
   if(!outcomes.isArray())throw invalid("Interaction outcomes are required.");
   for(var result:outcomes){String key=result.path("consumer").asText()+"\n"+result.path("interaction").asText();if(!expected.contains(key)||!seen.add(key))throw invalid("Unexpected or duplicate interaction outcome.");String status=result.path("status").asText();if(status.equals("PASS"))passed++;else if(!status.equals("FAIL"))throw invalid("Unknown interaction status.");}
   if(expected.isEmpty()||!seen.equals(expected)||nativeReport.path("expectedInteractions").asInt(-1)!=expected.size()||nativeReport.path("executedInteractions").asInt(-1)!=seen.size()||nativeReport.path("passedInteractions").asInt(-1)!=passed)throw invalid("Missing/zero interactions or inconsistent counts cannot produce verification evidence.");
   String status=passed==expected.size()?"PASS":"FAIL";if(!status.equals(nativeReport.path("status").asText()))throw invalid("Aggregate result disagrees with interaction outcomes.");
   UUID id=UUID.randomUUID();var report=new LinkedHashMap<String,Object>();report.put("id",id);report.put("lineId",line);report.put("providerImageId",image);report.put("configurationHash",config);report.put("status",status);report.put("releaseAuthorized",false);report.put("evidenceTrust","LOCAL_RUNNER_ATTESTATION");report.put("selectedContracts",selected);report.put("nativeEvidence",parse(evidence));
   String serialized;try{serialized=SpecProfile.JSON.writeValueAsString(report);}catch(Exception error){throw new IllegalStateException(error);}
   db.update("INSERT INTO contract_verification(id,line_id,provider_image_id,configuration_hash,status,report) VALUES (?,?,?,?,?,CAST(? AS jsonb))",id,line,image,config,status,serialized);
   for(UUID contract:ids)db.update("INSERT INTO verification_contract(verification_id,contract_id) VALUES (?,?)",id,contract);
   return Map.of("id",id,"status",status,"releaseAuthorized",false);
  });
 }
 public String verification(UUID id){return (String)one("SELECT report::text AS report FROM contract_verification WHERE id=?",id).get("report");}
 public List<Map<String,Object>> verifications(UUID line,int limit,int offset){bounds(limit,offset);one("SELECT id FROM api_line WHERE id=?",line);return db.queryForList("SELECT id,line_id,provider_image_id,configuration_hash,status,created_at FROM contract_verification WHERE line_id=? ORDER BY created_at DESC,id LIMIT ? OFFSET ?",line,limit,offset);}
}
