package dev.nexus.examples.provider;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fixed reference-provider profiles. The manifest declares immutable spec identities for enabled
 * routes.
 */
@Component
public final class ReleaseProfile {
  private final String profile;
  private final Map<String, Map<String, String>> surfaces;

  public ReleaseProfile(
      @Value("${orders.release.profile:all}") String profile,
      @Value("${orders.release.manifest:}") String manifest) {
    if (!Set.of("all", "v1", "coexist").contains(profile))
      throw new IllegalArgumentException("Unknown release profile");
    this.profile = profile;
    var result = new TreeMap<String, Map<String, String>>();
    if (!manifest.isBlank()) {
      var node = JsonMapper.builder().build().readTree(manifest);
      if (!node.isObject() || node.size() > 2)
        throw new IllegalArgumentException("Invalid manifest");
      for (var entry : node.properties()) {
        if (!Set.of("v1", "v2").contains(entry.getKey())
            || !entry.getValue().isObject()
            || entry.getValue().size() != 3) throw new IllegalArgumentException("Invalid surface");
        var value = entry.getValue();
        String line = value.path("lineId").asText(),
            revision = value.path("revisionId").asText(),
            hash = value.path("sha256").asText();
        UUID.fromString(line);
        UUID.fromString(revision);
        if (!hash.matches("[a-f0-9]{64}"))
          throw new IllegalArgumentException("Invalid spec digest");
        result.put(entry.getKey(), Map.of("lineId", line, "revisionId", revision, "sha256", hash));
      }
    }
    if (profile.equals("all") && !result.isEmpty()
        || profile.equals("v1") && !result.keySet().equals(Set.of("v1"))
        || profile.equals("coexist") && !result.keySet().equals(Set.of("v1", "v2")))
      throw new IllegalArgumentException("Manifest and enabled routes disagree");
    if (result.values().stream().map(x -> x.get("lineId")).distinct().count() != result.size())
      throw new IllegalArgumentException("Duplicate line");
    this.surfaces = Collections.unmodifiableMap(result);
  }

  public boolean enabled(String version) {
    return profile.equals("all")
        || version.equals("v1")
        || version.equals("v2") && profile.equals("coexist");
  }

  public Map<String, Object> describe() {
    return Map.of("profile", profile, "surfaces", surfaces, "legacyEnabled", profile.equals("all"));
  }
}
