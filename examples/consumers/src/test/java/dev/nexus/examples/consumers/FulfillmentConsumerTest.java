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
public class FulfillmentConsumerTest {
  @Pact(provider = "OrdersProvider", consumer = "fulfillment-worker")
  public RequestResponsePact fulfillment(PactDslWithProvider builder) {
    return builder
        .given("order 42 exists")
        .uponReceiving("fulfillment reads order 42 dispatch status")
        .path("/orders/42")
        .method("GET")
        .headers("Accept", "application/json")
        .willRespondWith()
        .status(200)
        .headers(Map.of("Content-Type", "application/json"))
        .body(new PactDslJsonBody().stringType("id", "42").stringType("status", "PAID"))
        .toPact();
  }

  @Test
  @PactTestFor(pactMethod = "fulfillment")
  void derivesDispatchInstructionUsingTheActualClient(MockServer server) throws Exception {
    assertEquals(
        "Dispatch order 42",
        new FulfillmentClient(URI.create(server.getUrl())).dispatchInstruction("42"));
  }
}
