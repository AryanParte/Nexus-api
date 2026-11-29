package dev.nexus.examples.consumers;

import static org.junit.jupiter.api.Assertions.assertEquals;

import au.com.dius.pact.consumer.MockServer;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.dsl.PactDslWithProvider;
import au.com.dius.pact.consumer.junit5.PactConsumerTest;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.RequestResponsePact;
import au.com.dius.pact.core.model.annotations.Pact;
import java.net.URI;
import java.util.Map;
import org.junit.jupiter.api.Test;

@PactConsumerTest
@PactTestFor(
    providerName = "OrdersProvider",
    hostInterface = "127.0.0.1",
    pactVersion = PactSpecVersion.V3)
public class InvoiceVersion1Test {
  @Pact(provider = "OrdersProvider", consumer = "invoice-worker")
  public RequestResponsePact invoice(PactDslWithProvider builder) {
    return builder
        .given("order 42 exists")
        .uponReceiving("invoice reads order 42 money")
        .path("/v1/orders/42")
        .method("GET")
        .headers("Accept", "application/json")
        .willRespondWith()
        .status(200)
        .headers(Map.of("Content-Type", "application/json"))
        .body(new PactDslJsonBody().integerType("totalCents", 1299L).stringType("currency", "USD"))
        .toPact();
  }

  @Test
  @PactTestFor(pactMethod = "invoice")
  void formatsTheInvoiceUsingTheActualClient(MockServer server) throws Exception {
    assertEquals(
        "USD 12.99", new InvoiceClient(URI.create(server.getUrl()), "v1").invoiceAmount("42"));
  }
}
