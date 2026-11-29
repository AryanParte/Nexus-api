package dev.nexus.examples.consumers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Small HTTP boundary shared by the actual example consumers. */
final class OrdersTransport {
  private final URI baseUrl;
  private final String prefix;
  private final ObjectMapper json = new ObjectMapper();

  OrdersTransport(URI baseUrl) {
    this(baseUrl, "");
  }

  OrdersTransport(URI baseUrl, String prefix) {
    if (!java.util.Set.of("", "/v1", "/v2").contains(prefix))
      throw new IllegalArgumentException("Unsupported API path prefix");
    this.baseUrl = baseUrl;
    this.prefix = prefix;
  }

  JsonNode fetch(String orderId) throws IOException, InterruptedException {
    if (!orderId.matches("[A-Za-z0-9_-]+")) {
      throw new IllegalArgumentException("Order ID must be a simple path segment");
    }
    var request =
        HttpRequest.newBuilder(baseUrl.resolve(prefix + "/orders/" + orderId))
            .timeout(Duration.ofSeconds(5))
            .header("Accept", "application/json")
            .header("X-Request-Id", java.util.UUID.randomUUID().toString())
            .GET()
            .build();
    try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()) {
      var response = client.send(request, HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() != 200) {
        throw new IOException("Orders provider returned HTTP " + response.statusCode());
      }
      return json.readTree(response.body());
    }
  }

  static String requiredText(JsonNode order, String property) throws IOException {
    var value = order.get(property);
    if (value == null || !value.isTextual() || value.textValue().isBlank()) {
      throw new IOException("Expected non-empty text property: " + property);
    }
    return value.textValue();
  }
}
