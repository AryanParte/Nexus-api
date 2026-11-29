package dev.nexus;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import static org.junit.jupiter.api.Assertions.*;

class ConfigurationValidationTest {
    @Test void missingDatabasePasswordFailsBeforeAttemptingConnection() {
        RuntimeException failure = assertThrows(RuntimeException.class, () -> new SpringApplicationBuilder(NexusApplication.class)
                .web(WebApplicationType.NONE).run("--nexus.database.password=", "--nexus.database.url=jdbc:postgresql://127.0.0.1:1/nexus"));
        assertTrue(causes(failure).contains("password"), causes(failure));
    }
    @Test void unsafeOriginAndUnboundedPoolAreRejected() {
        RuntimeException failure = assertThrows(RuntimeException.class, () -> new SpringApplicationBuilder(NexusApplication.class)
                .web(WebApplicationType.NONE).run("--nexus.database.password=local-test-only", "--nexus.database.max-pool-size=100",
                        "--nexus.database.url=jdbc:postgresql://127.0.0.1:1/nexus", "--nexus.allowed-origins=*"));
        String causes = causes(failure);
        assertTrue(causes.contains("maxPoolSize"), causes);
        assertTrue(causes.contains("originConfigurationValid"), causes);
    }
    private static String causes(Throwable failure) {
        StringBuilder messages = new StringBuilder();
        while (failure != null) { messages.append(failure.getMessage()).append('\n'); failure = failure.getCause(); }
        return messages.toString();
    }
}
