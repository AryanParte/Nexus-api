package dev.nexus.examples.provider;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class OrdersController {
  private final String mode;
  private final ReleaseProfile profile;

  public OrdersController(String mode) {
    this(mode, new ReleaseProfile("all", ""));
  }

  @org.springframework.beans.factory.annotation.Autowired
  public OrdersController(@Value("${orders.mode:normal}") String mode, ReleaseProfile profile) {
    this.profile = profile;
    if (!Set.of("normal", "removed-money", "wrong-type").contains(mode))
      throw new IllegalArgumentException("Unknown demo mode");
    this.mode = mode;
  }

  @GetMapping("/health")
  public Map<String, String> health() {
    return Map.of("status", "UP", "provider", "OrdersProvider", "mode", mode);
  }

  @GetMapping("/orders/{id}")
  public Map<String, Object> order(@PathVariable String id) {
    if (!profile.enabled("legacy")) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    return payload(id);
  }

  @GetMapping("/v1/orders/{id}")
  public Map<String, Object> versionOne(@PathVariable String id) {
    return payload(id);
  }

  @GetMapping("/__nexus/release")
  public Map<String, Object> release() {
    return Map.of("mode", mode, "routing", profile.describe());
  }

  private Map<String, Object> payload(String id) {
    if (!id.equals("42")) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    var result = new LinkedHashMap<String, Object>();
    result.put("id", "42");
    result.put("status", "PAID");
    result.put("currency", "USD");
    if (!mode.equals("removed-money"))
      result.put("totalCents", mode.equals("wrong-type") ? "not-a-number" : 1299);
    return result;
  }

  @GetMapping("/v2/orders/{id}")
  public Map<String, Object> orderV2(@PathVariable String id) {
    if (!profile.enabled("v2")) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    if (!id.equals("42")) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    return Map.of(
        "id", "42", "status", "PAID", "total", Map.of("amount", "12.99", "currency", "USD"));
  }
}
