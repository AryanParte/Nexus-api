package dev.nexus.releases;

import dev.nexus.registry.RegistryFailure;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RunnerAuthorization {
  private final String token;

  public RunnerAuthorization(@Value("${NEXUS_RUNNER_TOKEN:}") String token) {
    this.token = token;
  }

  public void require(String supplied) {
    if (token.length() < 32)
      throw new RegistryFailure(
          503,
          "RUNNER_DISABLED",
          "Configure a private runner token before using release operations.");
    if (supplied == null
        || supplied.length() > 256
        || !MessageDigest.isEqual(
            token.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8)))
      throw new RegistryFailure(403, "RUNNER_REQUIRED", "Authenticated local runner required.");
  }
}
