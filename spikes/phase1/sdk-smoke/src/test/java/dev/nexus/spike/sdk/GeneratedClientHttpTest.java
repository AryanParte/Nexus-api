package dev.nexus.spike.sdk;

import dev.nexus.spike.generated.ApiClient;
import dev.nexus.spike.generated.ApiException;
import dev.nexus.spike.generated.api.ProbeApi;
import dev.nexus.spike.generated.model.Health;
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GeneratedClientHttpTest {
    @Test void generatedNativeClientCallsRealSpringProviderAndDatabase() throws Exception {
        String base = System.getProperty("provider.url");
        assertNotNull(base, "Pass -Dprovider.url pointing at the running Phase 1 Spring provider");
        var apiClient = new ApiClient();
        var address = URI.create(base);
        apiClient.setScheme(address.getScheme()).setHost(address.getHost())
                .setPort(address.getPort()).setBasePath(address.getPath());
        apiClient.setConnectTimeout(Duration.ofSeconds(3));
        apiClient.setReadTimeout(Duration.ofSeconds(5));
        var api = new ProbeApi(apiClient);
        var health = api.getHealth();
        assertEquals("UP", health.getStatus());
        assertTrue(health.getJavaVersion().startsWith("25"), health.getJavaVersion());
        if (Boolean.getBoolean("database.expected")) {
            var database = api.getDatabaseProbe();
            assertEquals("UP", database.getStatus());
            assertTrue(database.getDatabaseVersion().startsWith("PostgreSQL 17."), database.getDatabaseVersion());
            assertEquals(42, database.getProbeValue());
        } else {
            var failure = assertThrows(ApiException.class, api::getDatabaseProbe);
            assertEquals(503, failure.getCode());
        }
    }

    @Test void generatedClientToleratesAdditionalResponseProperties() throws Exception {
        var health = new ApiClient().getObjectMapper().readValue(
                "{\"status\":\"UP\",\"javaVersion\":\"25\",\"futureField\":true}", Health.class);
        assertEquals("UP", health.getStatus());
        assertEquals("25", health.getJavaVersion());
    }
}
