package dev.nexus.spike.provider;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;
import java.util.Properties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Deliberately small real HTTP boundary used to prove the Phase 1 integrations. */
@RestController
public class SpikeController {
    private final boolean broken;
    private final String databaseUrl;
    private final String databaseUser;
    private final String databasePassword;

    public SpikeController(
            @Value("${nexus.spike.broken:false}") boolean broken,
            @Value("${nexus.spike.database-url:}") String databaseUrl,
            @Value("${nexus.spike.database-user:}") String databaseUser,
            @Value("${nexus.spike.database-password:}") String databasePassword) {
        this.broken = broken;
        this.databaseUrl = databaseUrl;
        this.databaseUser = databaseUser;
        this.databasePassword = databasePassword;
    }

    @GetMapping("/spike/health")
    public Health health() {
        return new Health("UP", Runtime.version().toString());
    }

    @GetMapping("/orders/{id}")
    public Map<String, Object> order(@PathVariable String id) {
        if (!"42".equals(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown fixture order");
        }
        return Map.of("id", "42", "status", "PAID", "totalCents",
                broken ? "not-a-number" : 1299, "currency", "USD");
    }

    @GetMapping("/spike/database")
    public DatabaseProbe database() {
        if (databaseUrl.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Database probe is not configured");
        }
        var properties = new Properties();
        properties.setProperty("user", databaseUser);
        properties.setProperty("password", databasePassword);
        properties.setProperty("connectTimeout", "5");
        properties.setProperty("socketTimeout", "5");
        try (var connection = DriverManager.getConnection(databaseUrl, properties);
             var statement = connection.prepareStatement("SELECT version(), 6 * 7")) {
            statement.setQueryTimeout(5);
            try (var row = statement.executeQuery()) {
                if (!row.next()) throw new SQLException("Probe returned no row");
                return new DatabaseProbe("UP", row.getString(1), row.getInt(2));
            }
        } catch (SQLException exception) {
            // Do not return JDBC URLs, credentials, or database exception text to clients.
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Database probe failed");
        }
    }

    public record Health(String status, String javaVersion) {}
    public record DatabaseProbe(String status, String databaseVersion, int probeValue) {}
}
