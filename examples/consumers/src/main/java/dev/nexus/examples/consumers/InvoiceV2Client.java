package dev.nexus.examples.consumers;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;

/**
 * Adapted invoice client: the version-2 amount is a decimal string, never a floating point number.
 */
public final class InvoiceV2Client {
  private final OrdersTransport transport;

  public InvoiceV2Client(URI baseUrl) {
    transport = new OrdersTransport(baseUrl, "/v2");
  }

  public String invoiceAmount(String orderId) throws IOException, InterruptedException {
    var order = transport.fetch(orderId);
    var total = order.get("total");
    if (total == null || !total.isObject()) throw new IOException("Expected money object: total");
    var amount = OrdersTransport.requiredText(total, "amount");
    if (!amount.matches("(?:0|[1-9][0-9]{0,15})\\.[0-9]{2}"))
      throw new IOException("Expected bounded decimal amount with two fractional digits");
    return OrdersTransport.requiredText(total, "currency")
        + " "
        + new BigDecimal(amount).toPlainString();
  }
}
