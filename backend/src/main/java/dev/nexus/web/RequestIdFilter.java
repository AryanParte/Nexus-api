package dev.nexus.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {
    public static final String ATTRIBUTE = "nexus.requestId";
    private static final Logger LOG = LoggerFactory.getLogger(RequestIdFilter.class);
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String supplied = request.getHeader("X-Request-Id");
        String id = supplied != null && supplied.matches("[A-Za-z0-9_-]{1,64}") ? supplied : UUID.randomUUID().toString();
        request.setAttribute(ATTRIBUTE, id);
        response.setHeader("X-Request-Id", id);
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("X-Frame-Options", "DENY");
        long start = System.nanoTime();
        try (var ignored = MDC.putCloseable("requestId", id)) {
            chain.doFilter(request, response);
        } finally {
            // Never log query strings, bodies, credentials, or arbitrary request headers.
            LOG.atInfo().addKeyValue("requestId", id).addKeyValue("method", request.getMethod())
                    .addKeyValue("status", response.getStatus()).addKeyValue("durationMs", (System.nanoTime()-start)/1_000_000)
                    .log("HTTP request completed");
        }
    }
}
