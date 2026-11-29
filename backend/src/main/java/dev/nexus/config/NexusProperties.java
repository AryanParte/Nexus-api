package dev.nexus.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("nexus")
public record NexusProperties(@NotNull @Valid Database database, @NotEmpty List<String> allowedOrigins,
                              @Min(1024) @Max(10485760) long maxUploadBytes) {
    public record Database(@NotBlank @Pattern(regexp = "jdbc:postgresql://.+") String url,
                           @NotBlank String user, @NotBlank String password,
                           @Min(1) @Max(16) int maxPoolSize) {
        @Override public String toString() { return "Database[url=<configured>, user=<configured>, password=<redacted>, maxPoolSize=" + maxPoolSize + "]"; }
    }
    @AssertTrue(message = "allowed origins must be exact http(s) localhost or 127.0.0.1 origins without paths")
    public boolean isOriginConfigurationValid() {
        if (allowedOrigins == null) return false;
        return allowedOrigins.stream().allMatch(value -> {
            try {
                URI uri = URI.create(value);
                return List.of("http", "https").contains(uri.getScheme())
                        && List.of("localhost", "127.0.0.1").contains(uri.getHost())
                        && uri.getUserInfo() == null && uri.getRawQuery() == null && uri.getRawFragment() == null
                        && uri.getPath().isEmpty() && uri.getPort() != 0 && uri.getPort() < 65536;
            } catch (RuntimeException invalid) { return false; }
        });
    }
}
