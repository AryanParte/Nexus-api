package dev.nexus.examples.consumers;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;

public final class InvoiceClient {
  private final OrdersTransport transport;

  public InvoiceClient(URI baseUrl) {
    transport = new OrdersTransport(baseUrl);
  }

  public InvoiceClient(URI baseUrl, String version) {
    if (!"v1".equals(version))
      throw new IllegalArgumentException("Use the v1 contract for this client");
    transport = new OrdersTransport(baseUrl, "/v1");
  }

  public String invoiceAmount(String orderId) throws IOException, InterruptedException {
    var order = transport.fetch(orderId);
    var cents = order.get("totalCents");
    if (cents == null || !cents.isIntegralNumber() || !cents.canConvertToLong()) {
      throw new IOException("Expected integer property: totalCents");
    }
    var currency = OrdersTransport.requiredText(order, "currency");
    return currency + " " + BigDecimal.valueOf(cents.longValue(), 2).toPlainString();
  }
}
