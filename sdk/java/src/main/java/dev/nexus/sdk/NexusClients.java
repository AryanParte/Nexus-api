package dev.nexus.sdk;

import dev.nexus.sdk.generated.ApiClient;
import dev.nexus.sdk.generated.ApiException;
import dev.nexus.sdk.generated.model.Problem;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;

/** Small configuration helpers; all endpoint/model code is generated from the management contract. */
public final class NexusClients {
  public static final String MUTATION_HEADER = "1";
  private NexusClients() {}

  public static ApiClient management(URI baseUri) {
    return management(baseUri, Duration.ofSeconds(3), Duration.ofSeconds(60));
  }

  public static ApiClient management(URI baseUri, Duration connectTimeout, Duration requestTimeout) {
    if (baseUri == null || !("http".equals(baseUri.getScheme()) || "https".equals(baseUri.getScheme()))
        || baseUri.getHost() == null || baseUri.getUserInfo() != null
        || baseUri.getQuery() != null || baseUri.getFragment() != null
        || !"/api/v1".equals(baseUri.getRawPath())
        || baseUri.getPort() == 0 || baseUri.getPort() > 65535) {
      throw new IllegalArgumentException("Use an absolute http(s) base URI ending in /api/v1 without credentials, query, or fragment.");
    }
    if (connectTimeout == null || connectTimeout.isZero() || connectTimeout.isNegative()
        || requestTimeout == null || requestTimeout.isZero() || requestTimeout.isNegative()) {
      throw new IllegalArgumentException("Timeouts must be positive.");
    }
    ApiClient client = new ApiClient();
    client.updateBaseUri(baseUri.toString());
    client.setHttpClientBuilder(HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER));
    client.setConnectTimeout(connectTimeout);
    client.setReadTimeout(requestTimeout);
    return client;
  }

  /** Use a separate client for trusted runner operations; never pass this credential to browser code. */
  public static ApiClient runner(URI baseUri, String token) {
    if (token == null || !token.matches("[\\x21-\\x7e]{32,256}")) {
      throw new IllegalArgumentException("A private runner credential of 32–256 printable non-space ASCII characters is required.");
    }
    ApiClient client = management(baseUri);
    client.setRequestInterceptor(builder -> {
      URI target = builder.build().uri();
      if (target.getRawPath().startsWith("/api/v1/runner/")) {
        if (!baseUri.getScheme().equals(target.getScheme())
            || !baseUri.getRawAuthority().equals(target.getRawAuthority())) {
          throw new IllegalStateException("Runner client destination changed; create a new client explicitly.");
        }
        builder.setHeader("X-Nexus-Runner", token);
      }
    });
    return client;
  }

  /** Parse a server problem without hiding the original HTTP/transport exception. */
  public static Optional<Problem> problem(ApiException failure) {
    if (failure.getResponseBody() == null) return Optional.empty();
    try {
      var problem = ApiClient.createDefaultObjectMapper().readValue(failure.getResponseBody(), Problem.class);
      return problem != null && problem.getCode() != null ? Optional.of(problem) : Optional.empty();
    } catch (java.io.IOException ignored) {
      return Optional.empty();
    }
  }
}
