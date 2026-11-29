package dev.nexus.contracts;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1")
public class ContractController {
 private final ContractService service;
 public ContractController(ContractService service){this.service=service;}
 public record ContractInput(@NotNull UUID bindingId,@NotBlank @Pattern(regexp="[a-f0-9]{64}") String consumerBuild,@NotBlank @Size(max=1048576) String pact){}
 public record VerificationInput(@NotNull UUID lineId,@NotNull @Size(min=1,max=100) List<@NotNull UUID> contractIds,@NotBlank @Pattern(regexp="sha256:[a-f0-9]{64}") String providerImageId,@NotBlank @Pattern(regexp="[a-f0-9]{64}") String configurationHash,@NotBlank @Size(max=1048576) String evidence){}
 @PostMapping("/contracts") @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> create(@Valid @RequestBody ContractInput input){return service.register(input.bindingId(),input.consumerBuild(),input.pact());}
 @GetMapping("/contracts/{id}") public Map<String,Object> get(@PathVariable UUID id){return service.get(id);}
 @GetMapping("/contracts/{id}/content") public ResponseEntity<byte[]> content(@PathVariable UUID id){return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).header("Content-Disposition","attachment; filename="+id+".json").body(service.content(id));}
 @GetMapping("/bindings/{id}/contracts") public List<Map<String,Object>> list(@PathVariable UUID id,@RequestParam(defaultValue="50") int limit,@RequestParam(defaultValue="0") int offset){return service.contracts(id,limit,offset);}
 @PostMapping("/verifications") @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> verify(@Valid @RequestBody VerificationInput input){return service.verify(input.lineId(),input.contractIds(),input.providerImageId(),input.configurationHash(),input.evidence());}
 @GetMapping(value="/verifications/{id}",produces="application/json") public String verification(@PathVariable UUID id){return service.verification(id);}
 @GetMapping(value="/verifications/{id}/report",produces="application/json") public ResponseEntity<String> download(@PathVariable UUID id){return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).header("Content-Disposition","attachment; filename=verification-"+id+".json").body(service.verification(id));}
 @GetMapping("/lines/{id}/verifications") public List<Map<String,Object>> history(@PathVariable UUID id,@RequestParam(defaultValue="50") int limit,@RequestParam(defaultValue="0") int offset){return service.verifications(id,limit,offset);}
}
