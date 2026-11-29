package dev.nexus.registry;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class RegistryController {
 private final JdbcTemplate db; private final TransactionTemplate tx; private final SpecificationValidator validator;
 public RegistryController(JdbcTemplate db,org.springframework.transaction.PlatformTransactionManager manager,SpecificationValidator validator){this.db=db;this.tx=new TransactionTemplate(manager);this.validator=validator;}
 public record ApiInput(@NotBlank @Pattern(regexp="[a-z][a-z0-9-]{0,79}") String name,@NotNull @Size(max=2000) String description,@NotBlank @Size(max=120) String owner){}
 public record LineInput(@NotBlank @Pattern(regexp="[a-zA-Z0-9][a-zA-Z0-9._-]{0,39}") String name){}
 public record SpecInput(@NotBlank @Size(max=80) String label,@NotBlank @Size(max=1048576) String specification){}
 public record ConsumerInput(@NotBlank @Pattern(regexp="[a-z][a-z0-9-]{0,79}") String name,@NotBlank @Size(max=120) String owner){}
 public record BindingInput(@NotNull UUID consumerId,@NotNull UUID lineId){}
 public record StateInput(@NotBlank String status,@NotNull @Min(0) Long expectedRevision){}
 public record ApiUpdate(@NotNull @Size(max=2000) String description,@NotBlank @Size(max=120) String owner,@NotNull @Min(0) Long expectedRevision){}
 private Map<String,Object> one(String sql,Object... args){var rows=db.queryForList(sql,args);if(rows.isEmpty())throw new RegistryFailure(404,"NOT_FOUND","Registry resource does not exist.");return rows.getFirst();}
 private void event(UUID id,String action,long revision){db.update("INSERT INTO registry_event(resource_id,action,revision) VALUES (?,?,?)",id,action,revision);}
 private List<Map<String,Object>> page(String table,String condition,List<Object> args,int limit,int offset){
  if(limit<1||limit>100||offset<0||offset>10000)throw new RegistryFailure(400,"INVALID_PAGE","limit must be 1–100 and offset 0–10000.");
  var values=new ArrayList<>(args);values.add(limit);values.add(offset);
  String columns=table.equals("spec_revision")?"id,line_id,label,sha256,created_at": "*";
  return db.queryForList("SELECT "+columns+" FROM "+table+condition+" ORDER BY id LIMIT ? OFFSET ?",values.toArray());
 }
 @PostMapping("/apis") @ResponseStatus(HttpStatus.CREATED)
 public Map<String,Object> createApi(@Valid @RequestBody ApiInput input){return tx.execute(s->{UUID id=UUID.randomUUID();db.update("INSERT INTO registry_api(id,name,description,owner) VALUES (?,?,?,?)",id,input.name(),input.description(),input.owner());event(id,"API_CREATED",0);return api(id);});}
 @GetMapping("/apis") public List<Map<String,Object>> apis(@RequestParam(defaultValue="50") int limit,@RequestParam(defaultValue="0") int offset){return page("registry_api","",List.of(),limit,offset);}
 @GetMapping("/apis/{id}") public Map<String,Object> api(@PathVariable UUID id){return one("SELECT * FROM registry_api WHERE id=?",id);}
 @PatchMapping("/apis/{id}") public Map<String,Object> update(@PathVariable UUID id,@Valid @RequestBody ApiUpdate input){return tx.execute(s->{api(id);int count=db.update("UPDATE registry_api SET description=?,owner=?,revision=revision+1 WHERE id=? AND revision=?",input.description(),input.owner(),id,input.expectedRevision());if(count==0)throw stale();event(id,"API_UPDATED",input.expectedRevision()+1);return api(id);});}
 @PostMapping("/apis/{apiId}/lines") @ResponseStatus(HttpStatus.CREATED)
 public Map<String,Object> createLine(@PathVariable UUID apiId,@Valid @RequestBody LineInput input){return tx.execute(s->{api(apiId);UUID id=UUID.randomUUID();db.update("INSERT INTO api_line(id,api_id,name) VALUES (?,?,?)",id,apiId,input.name());event(id,"LINE_CREATED",0);return line(id);});}
 @GetMapping("/apis/{apiId}/lines") public List<Map<String,Object>> lines(@PathVariable UUID apiId,@RequestParam(defaultValue="50") int limit,@RequestParam(defaultValue="0") int offset){api(apiId);return page("api_line"," WHERE api_id=?",List.of(apiId),limit,offset);}
 @GetMapping("/lines/{id}") public Map<String,Object> line(@PathVariable UUID id){return one("SELECT * FROM api_line WHERE id=?",id);}
 @PostMapping("/lines/{lineId}/revisions")
 public ResponseEntity<Map<String,Object>> upload(@PathVariable UUID lineId,@Valid @RequestBody SpecInput input){
  line(lineId);byte[] bytes=input.specification().getBytes(StandardCharsets.UTF_8);String hash=validator.validate(bytes);
  return tx.execute(s->{var parent=one("SELECT * FROM api_line WHERE id=? FOR UPDATE",lineId);
   if(parent.get("status").equals("RETIRED"))throw new RegistryFailure(409,"LINE_RETIRED","Cannot upload to a retired line.");
   var existing=db.queryForList("SELECT id,line_id,label,sha256,created_at FROM spec_revision WHERE line_id=? AND sha256=?",lineId,hash);
   if(!existing.isEmpty()){
    if(!existing.getFirst().get("label").equals(input.label()))throw new RegistryFailure(409,"DUPLICATE_CONTENT","These bytes already have a different label.");
    return ResponseEntity.ok(existing.getFirst());
   }
   UUID id=UUID.randomUUID();db.update("INSERT INTO spec_revision(id,line_id,label,content,sha256) VALUES (?,?,?,?,?)",id,lineId,input.label(),bytes,hash);
   db.update("UPDATE api_line SET revision=revision+1 WHERE id=?",lineId);event(lineId,"SPEC_REGISTERED",((Number)parent.get("revision")).longValue()+1);
   return ResponseEntity.status(201).body(revision(id));
  });
 }
 @GetMapping("/lines/{lineId}/revisions") public List<Map<String,Object>> revisions(@PathVariable UUID lineId,@RequestParam(defaultValue="50") int limit,@RequestParam(defaultValue="0") int offset){line(lineId);return page("spec_revision"," WHERE line_id=?",List.of(lineId),limit,offset);}
 @GetMapping("/revisions/{id}") public Map<String,Object> revision(@PathVariable UUID id){return one("SELECT id,line_id,label,sha256,created_at FROM spec_revision WHERE id=?",id);}
 @GetMapping("/revisions/{id}/content") public ResponseEntity<byte[]> content(@PathVariable UUID id){var row=one("SELECT content,sha256 FROM spec_revision WHERE id=?",id);return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM).eTag("\""+row.get("sha256")+"\"").header("Content-Disposition","attachment; filename=specification.openapi").body((byte[])row.get("content"));}
 @PostMapping("/consumers") @ResponseStatus(HttpStatus.CREATED)
 public Map<String,Object> createConsumer(@Valid @RequestBody ConsumerInput input){return tx.execute(s->{UUID id=UUID.randomUUID();db.update("INSERT INTO consumer(id,name,owner) VALUES (?,?,?)",id,input.name(),input.owner());event(id,"CONSUMER_CREATED",0);return consumer(id);});}
 @GetMapping("/consumers/{id}") public Map<String,Object> consumer(@PathVariable UUID id){return one("SELECT * FROM consumer WHERE id=?",id);}
 @GetMapping("/consumers") public List<Map<String,Object>> consumers(@RequestParam(defaultValue="50") int limit,@RequestParam(defaultValue="0") int offset){return page("consumer","",List.of(),limit,offset);}
 @PostMapping("/bindings") @ResponseStatus(HttpStatus.CREATED)
 public Map<String,Object> bind(@Valid @RequestBody BindingInput input){return tx.execute(s->{consumer(input.consumerId());var parent=one("SELECT * FROM api_line WHERE id=? FOR UPDATE",input.lineId());if(parent.get("status").equals("RETIRED"))throw new RegistryFailure(409,"LINE_RETIRED","Cannot bind to a retired line.");UUID id=UUID.randomUUID();db.update("INSERT INTO consumer_binding(id,consumer_id,line_id) VALUES (?,?,?)",id,input.consumerId(),input.lineId());event(id,"BINDING_CREATED",0);return binding(id);});}
 @GetMapping("/bindings/{id}") public Map<String,Object> binding(@PathVariable UUID id){return one("SELECT * FROM consumer_binding WHERE id=?",id);}
 @GetMapping("/lines/{lineId}/bindings") public List<Map<String,Object>> bindings(@PathVariable UUID lineId,@RequestParam(defaultValue="50") int limit,@RequestParam(defaultValue="0") int offset){line(lineId);return page("consumer_binding"," WHERE line_id=?",List.of(lineId),limit,offset);}
 @PatchMapping("/bindings/{id}/status") public Map<String,Object> bindingStatus(@PathVariable UUID id,@Valid @RequestBody StateInput input){return tx.execute(s->{var row=one("SELECT * FROM consumer_binding WHERE id=? FOR UPDATE",id);if(((Number)row.get("revision")).longValue()!=input.expectedRevision())throw stale();
  String old=(String)row.get("status");if(!old.equals("ACTIVE")||!input.status().equals("MIGRATING"))throw new RegistryFailure(409,"TRANSITION_REQUIRES_RELEASE","Only ACTIVE to MIGRATING is available before the verified migration workflow.");
  db.update("UPDATE consumer_binding SET status='MIGRATING',revision=revision+1 WHERE id=?",id);event(id,"MIGRATION_STARTED",input.expectedRevision()+1);return binding(id);});}
 private RegistryFailure stale(){return new RegistryFailure(409,"STALE_REVISION","Resource changed. Fetch its current revision before retrying.");}
}
