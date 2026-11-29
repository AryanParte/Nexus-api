package dev.nexus.examples.consumers;

import java.io.IOException;
import java.net.URI;

public final class FulfillmentClient {
  private final OrdersTransport transport;

  public FulfillmentClient(URI baseUrl) {
    transport = new OrdersTransport(baseUrl);
  }

  public FulfillmentClient(URI baseUrl, String version) {
    if (!"v1".equals(version))
      throw new IllegalArgumentException("Use the v1 contract for this client");
    transport = new OrdersTransport(baseUrl, "/v1");
  }

  public String dispatchInstruction(String orderId) throws IOException, InterruptedException {
    var order = transport.fetch(orderId);
    var id = OrdersTransport.requiredText(order, "id");
    var status = OrdersTransport.requiredText(order, "status");
    return "PAID".equals(status) ? "Dispatch order " + id : "Hold order " + id;
  }
}
