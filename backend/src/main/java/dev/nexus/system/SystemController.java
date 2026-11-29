package dev.nexus.system;

import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SystemController {
    private final JdbcTemplate jdbc;
    private final String schemaVersion;
    private final Instant startedAt;

    public SystemController(JdbcTemplate jdbc, Flyway flyway, Instant startedAt) {
        this.jdbc = jdbc; this.startedAt = startedAt;
        var migration = flyway.info().current();
        if (migration == null) throw new IllegalStateException("No completed database migration");
        this.schemaVersion = migration.getVersion().getVersion();
    }

    @GetMapping("/api/v1/system")
    public SystemStatus status() {
        UUID installation = jdbc.queryForObject("SELECT installation_id FROM platform_installation WHERE singleton = TRUE", UUID.class);
        return new SystemStatus("Nexus", "0.1.0", "UP", installation, startedAt,
                new DatabaseStatus("UP"), schemaVersion);
    }

    public record SystemStatus(String name, String version, String status, UUID installationId,
                               Instant startedAt, DatabaseStatus database, String schemaVersion) {}
    public record DatabaseStatus(String status) {}
}
