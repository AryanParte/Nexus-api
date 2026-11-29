package dev.nexus.examples.consumers;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ContractInventoryTest {
  @TempDir Path directory;

  @Test
  void refusesMissingDirectory() {
    assertThrows(IOException.class, () -> ContractInventory.inspect(directory.resolve("missing")));
  }

  @Test
  void refusesEmptySelection() {
    var error = assertThrows(IOException.class, () -> ContractInventory.inspect(directory));
    assertTrue(error.getMessage().contains("zero interactions"));
  }

  @Test
  void refusesMissingConsumerEvenIfOtherConsumerExists() throws Exception {
    write("invoice-worker", "[{}]");
    var error = assertThrows(IOException.class, () -> ContractInventory.inspect(directory));
    assertTrue(error.getMessage().contains("Missing required consumer"));
  }

  @Test
  void refusesZeroInteractionContract() throws Exception {
    write("invoice-worker", "[]");
    write("fulfillment-worker", "[{}]");
    var error = assertThrows(IOException.class, () -> ContractInventory.inspect(directory));
    assertTrue(error.getMessage().contains("No interactions"));
  }

  @Test
  void capturesExactRequiredContractHashesAndCounts() throws Exception {
    write("invoice-worker", "[{}]");
    write("fulfillment-worker", "[{},{}]");
    var inventory = ContractInventory.inspect(directory);
    assertEquals(2, inventory.size());
    assertEquals(3, inventory.stream().mapToInt(ContractInventory.Entry::interactions).sum());
    assertTrue(inventory.stream().allMatch(entry -> entry.sha256().matches("[a-f0-9]{64}")));
    var before =
        inventory.stream()
            .filter(entry -> entry.consumer().equals("invoice-worker"))
            .findFirst()
            .orElseThrow();
    write("invoice-worker", "[{\"description\":\"changed\"}]");
    var after =
        ContractInventory.inspect(directory).stream()
            .filter(entry -> entry.consumer().equals("invoice-worker"))
            .findFirst()
            .orElseThrow();
    assertNotEquals(before.sha256(), after.sha256());
  }

  @Test
  void verifiesExplicitSingleConsumerWithoutAcceptingExtras() throws Exception {
    write("invoice-worker", "[{}]");
    assertEquals(
        1, ContractInventory.inspect(directory, java.util.Set.of("invoice-worker")).size());
    write("fulfillment-worker", "[{}]");
    assertThrows(
        IOException.class,
        () -> ContractInventory.inspect(directory, java.util.Set.of("invoice-worker")));
    assertThrows(IOException.class, () -> ContractInventory.inspect(directory, java.util.Set.of()));
    assertThrows(
        IOException.class, () -> ContractInventory.inspect(directory, java.util.Set.of("unknown")));
  }

  private void write(String consumer, String interactions) throws IOException {
    Files.writeString(
        directory.resolve(consumer + ".json"),
        """
        {"consumer":{"name":"%s"},"provider":{"name":"OrdersProvider"},"interactions":%s}
        """
            .formatted(consumer, interactions));
  }
}
