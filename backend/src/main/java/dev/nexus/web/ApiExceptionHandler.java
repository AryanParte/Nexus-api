package dev.nexus.web;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);
    @Override protected ResponseEntity<Object> handleExceptionInternal(Exception exception, Object body,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String code = switch (status.value()) {
            case 400 -> "INVALID_REQUEST";
            case 404 -> "NOT_FOUND";
            case 405 -> "METHOD_NOT_ALLOWED";
            case 413 -> "PAYLOAD_TOO_LARGE";
            case 415 -> "UNSUPPORTED_MEDIA_TYPE";
            default -> "REQUEST_FAILED";
        };
        String detail = switch (status.value()) {
            case 400 -> "Request validation failed. Check its syntax and required fields.";
            case 404 -> "The requested resource does not exist.";
            case 405 -> "This resource does not support the requested method.";
            default -> "The request could not be processed.";
        };
        HttpServletRequest servlet = ((ServletWebRequest)request).getRequest();
        var title = HttpStatus.resolve(status.value());
        return ResponseEntity.status(status).headers(headers).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(ApiProblem.of(status, title == null ? "Request failed" : title.getReasonPhrase(), detail, code, servlet));
    }

    @ExceptionHandler(dev.nexus.registry.RegistryFailure.class)
    ResponseEntity<ApiProblem> registry(dev.nexus.registry.RegistryFailure e,HttpServletRequest request){
        var status=HttpStatus.valueOf(e.status);
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(ApiProblem.of(status,status.getReasonPhrase(),e.getMessage(),e.code,request));
    }
    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    ResponseEntity<ApiProblem> conflict(Exception e,HttpServletRequest request){
        return ResponseEntity.status(409).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(ApiProblem.of(HttpStatus.CONFLICT,"Conflict","A unique identity or immutable resource constraint was violated.","REGISTRY_CONFLICT",request));
    }
    @ExceptionHandler(org.springframework.jdbc.UncategorizedSQLException.class)
    ResponseEntity<ApiProblem> registryLock(org.springframework.jdbc.UncategorizedSQLException exception,HttpServletRequest request){
        if ("55000".equals(exception.getSQLException().getSQLState())) return ResponseEntity.status(409).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(ApiProblem.of(HttpStatus.CONFLICT,"Registry frozen","A release requires completion or recovery before registry changes.","REGISTRY_FROZEN",request));
        return databaseUnavailable(exception,request);
    }
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ApiProblem> databaseUnavailable(DataAccessException exception, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(ApiProblem.of(HttpStatus.SERVICE_UNAVAILABLE, "Service Unavailable", "The database is temporarily unavailable.", "DATABASE_UNAVAILABLE", request));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiProblem> unexpected(Exception exception, HttpServletRequest request) {
        LOG.atError()
                .addKeyValue("exceptionType", exception.getClass().getName()).log("Unhandled request failure");
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(ApiProblem.of(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error", "An unexpected server error occurred.", "INTERNAL_ERROR", request));
    }
}
