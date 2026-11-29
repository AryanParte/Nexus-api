package dev.nexus.examples.consumers;

import au.com.dius.pact.core.model.Interaction;
import au.com.dius.pact.core.model.Pact;
import au.com.dius.pact.provider.junit5.HttpTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.junit.jupiter.api.Assertions.*;

@Provider("OrdersProvider")
@PactFolder("${pact.verification.dir}")
class ProviderVerificationIT {
    private static List<ContractInventory.Entry> inventory = List.of();
    private static final List<Map<String, String>> outcomes = new ArrayList<>();
    private static URI providerUrl;

    @BeforeAll
    static void validateRequiredSelection() throws Exception {
        inventory = ContractInventory.inspect(Path.of(System.getProperty("pact.verification.dir")));
        providerUrl = URI.create(System.getProperty("provider.url"));
        if (!"http".equals(providerUrl.getScheme()) || !"127.0.0.1".equals(providerUrl.getHost())
                || providerUrl.getPort() < 1 || providerUrl.getUserInfo() != null
                || providerUrl.getQuery() != null || providerUrl.getFragment() != null
                || !(providerUrl.getPath().isEmpty() || "/".equals(providerUrl.getPath()))) {
            throw new IllegalArgumentException("local demo provider target must be http://127.0.0.1:<port>");
        }
    }

    @BeforeEach
    void target(PactVerificationContext context) {
        assertNotNull(context, "No Pact verification context was selected");
        context.setTarget(new HttpTestTarget(providerUrl.getHost(), providerUrl.getPort(), "/"));
    }

    @State("order 42 exists")
    void deterministicOrder() {
        // The stateless local demo provider always contains this fixture. No setup endpoint is exposed.
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verifyRealHttpBoundary(PactVerificationContext context, Pact pact, Interaction interaction) {
        var result = new LinkedHashMap<String, String>();
        result.put("consumer", pact.getConsumer().getName());
        result.put("interaction", interaction.getDescription());
        try {
            context.verifyInteraction();
            result.put("status", "PASS");
        } catch (AssertionError | RuntimeException failure) {
            result.put("status", "FAIL");
            result.put("failureType", failure.getClass().getSimpleName());
            String message = failure.getMessage();
            if (message != null) {
                result.put("failureMessage", message.substring(0, Math.min(message.length(), 4096)));
            }
            throw failure;
        } finally {
            outcomes.add(result);
        }
    }

    @AfterAll
    static void recordEvidenceAndCheckCoverage() throws Exception {
        var expected = inventory.stream().mapToInt(ContractInventory.Entry::interactions).sum();
        var passed = outcomes.stream().filter(result -> "PASS".equals(result.get("status"))).count();
        var evidence = new LinkedHashMap<String, Object>();
        evidence.put("kind", "local-pact-verification");
        evidence.put("providerName", "OrdersProvider");
        evidence.put("recordedAt", Instant.now().toString());
        evidence.put("providerUrl", System.getProperty("provider.url"));
        evidence.put("providerIdentity", System.getProperty("provider.identity"));
        evidence.put("pactVersion", System.getProperty("pact.version"));
        evidence.put("junitVersion", System.getProperty("junit.version"));
        evidence.put("javaVersion", System.getProperty("java.version"));
        evidence.put("contracts", inventory);
        evidence.put("expectedInteractions", expected);
        evidence.put("executedInteractions", outcomes.size());
        evidence.put("passedInteractions", passed);
        evidence.put("status", expected > 0 && expected == outcomes.size() && passed == expected ? "PASS" : "FAIL");
        evidence.put("outcomes", outcomes);
        var path = Path.of(System.getProperty("verification.evidence"));
        Files.createDirectories(path.toAbsolutePath().getParent());
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(path.toFile(), evidence);
        assertTrue(expected > 0, "No required interactions were selected");
        assertEquals(expected, outcomes.size(), "Not all required interactions were verified");
    }
}
