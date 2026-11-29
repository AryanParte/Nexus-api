package dev.nexus.examples.consumers;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Runs the actual independently compiled consumer implementations against one local deployment. */
public final class ConsumerTraffic {
  public static void main(String[] args) throws Exception {
    if (args.length != 4)
      throw new IllegalArgumentException("origin invoice-version rounds output.json");
    URI origin = URI.create(args[0]);
    String version = args[1];
    int rounds = Integer.parseInt(args[2]);
    if (!"http".equals(origin.getScheme())
        || !"127.0.0.1".equals(origin.getHost())
        || origin.getPort() < 1
        || origin.getUserInfo() != null
        || origin.getQuery() != null
        || origin.getFragment() != null
        || !origin.getPath().isEmpty()
        || !Set.of("v1", "v2").contains(version)
        || rounds < 1
        || rounds > 200)
      throw new IllegalArgumentException("Expected a loopback origin and bounded workload");
    var invoice1 = new InvoiceClient(origin, "v1");
    var invoice2 = new InvoiceV2Client(origin);
    var fulfillment = new FulfillmentClient(origin, "v1");
    var rows = new ArrayList<Map<String, Object>>();
    long start = System.nanoTime();
    for (int i = 0; i < rounds; i++) {
      String amount =
          version.equals("v1") ? invoice1.invoiceAmount("42") : invoice2.invoiceAmount("42");
      String dispatch = fulfillment.dispatchInstruction("42");
      if (!amount.equals("USD 12.99") || !dispatch.equals("Dispatch order 42"))
        throw new IllegalStateException("Consumer result changed");
      rows.add(
          Map.of(
              "invoiceVersion",
              version,
              "invoice",
              amount,
              "fulfillmentVersion",
              "v1",
              "fulfillment",
              dispatch));
      Thread.sleep(250);
    }
    var output = Path.of(args[3]);
    Files.createDirectories(output.toAbsolutePath().getParent());
    new ObjectMapper()
        .writerWithDefaultPrettyPrinter()
        .writeValue(
            output.toFile(),
            Map.of(
                "status",
                "PASS",
                "requests",
                rounds * 2,
                "invoiceVersion",
                version,
                "fulfillmentVersion",
                "v1",
                "elapsedMillis",
                (System.nanoTime() - start) / 1_000_000,
                "results",
                rows));
  }
}
