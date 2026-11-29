package dev.nexus.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatusCode;

/** RFC 9457-compatible envelope shared by servlet filters and MVC errors. */
public record ApiProblem(String type, String title, int status, String detail,
                         String instance, String code, String requestId) {
    public static ApiProblem of(HttpStatusCode status, String title, String detail, String code, HttpServletRequest request) {
        return new ApiProblem("about:blank", title, status.value(), detail, request.getRequestURI(), code,
                String.valueOf(request.getAttribute(RequestIdFilter.ATTRIBUTE)));
    }
}
