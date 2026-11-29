package dev.nexus.examples.provider;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class OrdersControllerTest {
  @Test
  void fixtureModesRetainFulfillmentSurface() {
    for (var mode : java.util.List.of("normal", "removed-money", "wrong-type"))
      assertEquals("PAID", new OrdersController(mode).order("42").get("status"));
    assertEquals(1299, new OrdersController("normal").order("42").get("totalCents"));
    assertFalse(new OrdersController("removed-money").order("42").containsKey("totalCents"));
    assertEquals("not-a-number", new OrdersController("wrong-type").order("42").get("totalCents"));
  }

  @Test
  void rejectsUnsupportedModeAndOrder() {
    assertThrows(IllegalArgumentException.class, () -> new OrdersController("unknown"));
    assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () -> new OrdersController("normal").order("bad"));
  }
}
