package dev.nexus.web;

import dev.nexus.config.NexusProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class MutationProtectionFilter extends OncePerRequestFilter {
    private static final Set<String> SAFE = Set.of("GET", "HEAD", "OPTIONS");
    private final NexusProperties properties;
    private final ObjectMapper json;
    public MutationProtectionFilter(NexusProperties properties, ObjectMapper json) { this.properties=properties; this.json=json; }

    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (SAFE.contains(request.getMethod())) { chain.doFilter(request, response); return; }
        String origin = request.getHeader("Origin");
        if (!"1".equals(request.getHeader("X-Nexus-Request"))
                || (origin != null && !properties.allowedOrigins().contains(origin))) {
            reject(response, request, HttpStatus.FORBIDDEN, "MUTATION_FORBIDDEN", "Mutation requires the Nexus request header and an allowed browser origin.");
            return;
        }
        if (request.getContentLengthLong() < 0) {
            reject(response, request, HttpStatus.LENGTH_REQUIRED, "LENGTH_REQUIRED", "Mutations require a fixed Content-Length; streamed uploads are not supported yet.");
            return;
        }
        if (request.getContentLengthLong() > properties.maxUploadBytes()) {
            reject(response, request, HttpStatus.PAYLOAD_TOO_LARGE, "PAYLOAD_TOO_LARGE", "Request exceeds the configured upload limit.");
            return;
        }
        String content = request.getContentType();
        try {
            MediaType type = content == null ? null : MediaType.parseMediaType(content);
            if (type == null || !type.isConcrete() || !(MediaType.APPLICATION_JSON.isCompatibleWith(type)
                    || ("application".equals(type.getType()) && type.getSubtype().endsWith("+json"))
                    || MediaType.MULTIPART_FORM_DATA.isCompatibleWith(type))) {
                reject(response, request, HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "Use JSON or multipart form data for mutations.");
                return;
            }
        } catch (IllegalArgumentException invalid) {
            reject(response, request, HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "Invalid mutation content type.");
            return;
        }
        chain.doFilter(request, response);
    }

    private void reject(HttpServletResponse response, HttpServletRequest request, HttpStatus status, String code, String detail) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), ApiProblem.of(status, status.getReasonPhrase(), detail, code, request));
    }
}
