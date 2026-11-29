package dev.nexus.examples.consumers;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/** A deliberately narrow local selection guard, not a Pact Broker replacement. */
final class ContractInventory {
  static final Set<String> REQUIRED_CONSUMERS = Set.of("invoice-worker", "fulfillment-worker");

  record Entry(String consumer, String file, String sha256, int interactions) {}

  static List<Entry> inspect(Path directory) throws IOException {
    return inspect(directory, REQUIRED_CONSUMERS);
  }

  static List<Entry> inspect(Path directory, Set<String> required) throws IOException {
    if (required.isEmpty() || !REQUIRED_CONSUMERS.containsAll(required))
      throw new IOException("Unsupported or empty required consumer selection");
    if (!Files.isDirectory(directory)) {
      throw new IOException("Required Pact directory is missing: " + directory);
    }
    List<Path> files;
    try (var listing = Files.list(directory)) {
      files =
          listing.filter(path -> path.getFileName().toString().endsWith(".json")).sorted().toList();
    }
    if (files.isEmpty()) {
      throw new IOException("No Pact files selected; zero interactions must never pass");
    }
    var json = new ObjectMapper();
    var entries = new ArrayList<Entry>();
    var consumers = new HashSet<String>();
    for (var file : files) {
      byte[] content = Files.readAllBytes(file);
      var pact = json.readTree(content);
      var consumer = pact.path("consumer").path("name").asText();
      if (!"OrdersProvider".equals(pact.path("provider").path("name").asText())) {
        throw new IOException("Unexpected provider in " + file);
      }
      if (!required.contains(consumer) || !consumers.add(consumer)) {
        throw new IOException("Unknown or duplicate consumer in " + file + ": " + consumer);
      }
      var interactions = pact.path("interactions");
      if (!interactions.isArray() || interactions.isEmpty()) {
        throw new IOException("No interactions for required consumer " + consumer);
      }
      entries.add(
          new Entry(consumer, file.getFileName().toString(), sha256(content), interactions.size()));
    }
    if (!consumers.equals(required)) {
      throw new IOException("Missing required consumer contracts; selected " + consumers);
    }
    return List.copyOf(entries);
  }

  private static String sha256(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }
}
