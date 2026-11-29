package dev.nexus.examples.provider;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ProviderTelemetryFilter extends OncePerRequestFilter {
  private final MeterRegistry meters;
  private final boolean controls;

  public ProviderTelemetryFilter(
      MeterRegistry meters, @Value("${orders.demo-controls:false}") boolean controls) {
    this.meters = meters;
    this.controls = controls;
    for (String version : new String[] {"v1", "v2", "legacy"})
      for (String outcome : new String[] {"SUCCESS", "CLIENT_ERROR", "SERVER_ERROR", "ERROR"})
        meters.timer("nexus.provider.requests", "api_version", version, "outcome", outcome);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String supplied = request.getHeader("X-Request-Id");
    String id =
        supplied != null && supplied.matches("[A-Za-z0-9_-]{1,64}")
            ? supplied
            : UUID.randomUUID().toString();
    response.setHeader("X-Request-Id", id);
    String path = request.getRequestURI();
    String version =
        path.matches("/v1/orders/[^/]+")
            ? "v1"
            : path.matches("/v2/orders/[^/]+")
                ? "v2"
                : path.matches("/orders/[^/]+") ? "legacy" : "other";
    boolean measured = !version.equals("other") && request.getMethod().equals("GET");
    long start = System.nanoTime();
    boolean completed = false;
    try (var ignored = MDC.putCloseable("requestId", id)) {
      if (controls && measured && "slow".equals(request.getHeader("X-Nexus-Demo"))) {
        try {
          Thread.sleep(120);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          throw new ServletException("Interrupted demo delay", e);
        }
      }
      if (controls && measured && "error".equals(request.getHeader("X-Nexus-Demo"))) {
        response.setStatus(503);
        response.setContentType("application/json");
        response.getWriter().write("{\"code\":\"DEMO_UNAVAILABLE\"}");
      } else chain.doFilter(request, response);
      completed = true;
    } finally {
      String outcome =
          !completed
              ? "ERROR"
              : response.getStatus() >= 500
                  ? "SERVER_ERROR"
                  : response.getStatus() >= 400 ? "CLIENT_ERROR" : "SUCCESS";
      if (measured)
        meters
            .timer("nexus.provider.requests", "api_version", version, "outcome", outcome)
            .record(System.nanoTime() - start, TimeUnit.NANOSECONDS);
      // Only finite route categories and validated correlation IDs; never raw URLs, query strings
      // or headers.
      LoggerFactory.getLogger(getClass())
          .atInfo()
          .addKeyValue("requestId", id)
          .addKeyValue("apiVersion", version)
          .addKeyValue("status", response.getStatus())
          .addKeyValue("durationMs", (System.nanoTime() - start) / 1_000_000)
          .log("Provider request completed");
    }
  }
}
