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
public class InvoiceVersion2Test {
  @Pact(provider = "OrdersProvider", consumer = "invoice-worker")
  public RequestResponsePact invoice(PactDslWithProvider builder) {
    return builder
        .given("order 42 exists")
        .uponReceiving("invoice reads order 42 money")
        .path("/v2/orders/42")
        .method("GET")
        .headers("Accept", "application/json")
        .willRespondWith()
        .status(200)
        .headers(Map.of("Content-Type", "application/json"))
        .body(
            new PactDslJsonBody()
                .object("total")
                .stringType("amount", "12.99")
                .stringType("currency", "USD")
                .closeObject())
        .toPact();
  }

  @Test
  @PactTestFor(pactMethod = "invoice")
  void formatsTheInvoiceUsingTheActualClient(MockServer server) throws Exception {
    assertEquals("USD 12.99", new InvoiceV2Client(URI.create(server.getUrl())).invoiceAmount("42"));
  }
}
