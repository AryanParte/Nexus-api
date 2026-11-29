package dev.nexus.registry;
import dev.nexus.specification.OasdiffEngine;
import dev.nexus.specification.SpecProfile;
import java.nio.file.Path;
import java.util.concurrent.Semaphore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
@Component
public class SpecificationValidator {
 private final OasdiffEngine engine;
 private final Semaphore slots=new Semaphore(2);
 public SpecificationValidator(@Value("${NEXUS_OASDIFF_PATH:/usr/local/bin/oasdiff}") String executable){
  engine=new OasdiffEngine(Path.of(executable),Path.of(System.getProperty("java.io.tmpdir"),"nexus-validation"));
 }
 public String validate(byte[] content){
  if(content.length>SpecProfile.MAX_BYTES) throw new RegistryFailure(413,"PAYLOAD_TOO_LARGE","Specification exceeds 1 MiB.");
  if(!slots.tryAcquire()) throw new RegistryFailure(503,"VALIDATOR_BUSY","Specification validation is busy. Retry later.");
  try {
   var result=engine.analyze(content,content);
   switch(result.status()){
    case INVALID,UNSUPPORTED -> throw new RegistryFailure(422,"SPEC_"+result.status(),"Specification rejected: "+result.message());
    case ERROR -> throw new RegistryFailure(503,"VALIDATOR_UNAVAILABLE","Specification validation could not complete.");
    default -> {return SpecProfile.sha256(content);}
   }
  } finally {slots.release();}
 }
}
