package com.claimflow.shared.web;

import com.claimflow.shared.application.InvalidRequestException;
import com.claimflow.shared.domain.ActionForbiddenException;
import com.claimflow.shared.domain.DomainConflictException;
import com.claimflow.shared.domain.DomainException;
import com.claimflow.shared.domain.DomainRuleViolationException;
import com.claimflow.shared.domain.ResourceNotFoundException;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.List;
import java.util.Map;

/**
 * Turns every exception into a consistent JSON error response. This is the only place where
 * exceptions become HTTP status codes.
 *
 * <p>Errors follow the standard "problem details" format (RFC 9457), for example:
 * <pre>
 * HTTP 422
 * { "title": "Business rule violated", "status": 422,
 *   "detail": "Approved amount SGD 100000.00 exceeds sum insured less excess (SGD 79400.00)",
 *   "code": "AMOUNT_EXCEEDS_COVER",          // stable: the UI/tests can switch on it
 *   "correlationId": "d268337b-..." }        // quote it to support; it is in every log line
 * </pre>
 *
 * <p>Which exception gives which status:
 * <ul>
 *   <li>{@code ResourceNotFoundException}: 404 (doesn't exist, or you may not see it)</li>
 *   <li>{@code ActionForbiddenException}: 403 (wrong person: not your claim, not assigned to you)</li>
 *   <li>{@code DomainConflictException} / optimistic lock: 409 (wrong state, or someone changed it first)</li>
 *   <li>{@code DomainRuleViolationException}: 422 (valid request, but breaks a business rule)</li>
 *   <li>Bad JSON / failed validation: 400, with a list of field errors</li>
 *   <li>Anything unexpected: 500 with a generic message. The stack trace goes to the log, never to the client.</li>
 * </ul>
 * (Your IDE may say these handler methods are "never used". Spring calls them by reflection.)
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(DomainException.class)
    ProblemDetail handleDomain(DomainException ex) {
        HttpStatus status = statusFor(ex);
        log.info("Request rejected: {} {}", status.value(), ex.code());
        return Problems.of(status, ex.code(), titleFor(status), ex.getMessage());
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail handleOptimisticLock(OptimisticLockingFailureException ex) {
        return Problems.of(HttpStatus.CONFLICT, "CONCURRENT_MODIFICATION", "Concurrent modification",
                "The claim was changed by someone else. Reload and try again.");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail handleIntegrity(DataIntegrityViolationException ex) {
        log.warn("Data integrity violation", ex);
        return Problems.of(HttpStatus.CONFLICT, "CONFLICT", "Conflict",
                "The request conflicts with existing data. Retry or reload.");
    }

    @ExceptionHandler(InvalidRequestException.class)
    ProblemDetail handleInvalidRequest(InvalidRequestException ex) {
        return Problems.validation(List.of(Map.of("field", ex.field(), "message", ex.getMessage())));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ProblemDetail handleConstraintViolation(ConstraintViolationException ex) {
        return Problems.validation(ex.getConstraintViolations().stream()
                .map(v -> Map.of("field", leaf(v.getPropertyPath().toString()), "message", v.getMessage()))
                .toList());
    }

    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        return Problems.of(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Forbidden", "You are not allowed to do this");
    }

    /** Last-resort boundary handler: log with correlation id, return a generic 500 without internals. */
    @ExceptionHandler(RuntimeException.class)
    ProblemDetail handleUnexpected(RuntimeException ex) {
        log.error("Unhandled error", ex);
        return Problems.of(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Internal error",
                "Something went wrong. Quote the correlation id when reporting this.");
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> Map.of("field", e.getField(), "message", String.valueOf(e.getDefaultMessage())))
                .toList();
        return ResponseEntity.badRequest().body(Problems.validation(errors));
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
                                                                            HttpHeaders headers,
                                                                            HttpStatusCode status,
                                                                            WebRequest request) {
        List<Map<String, String>> errors = ex.getParameterValidationResults().stream()
                .flatMap(r -> r.getResolvableErrors().stream().map(e -> Map.of(
                        "field", r.getMethodParameter().getParameterName() == null ? "parameter"
                                : r.getMethodParameter().getParameterName(),
                        "message", String.valueOf(e.getDefaultMessage()))))
                .toList();
        return ResponseEntity.badRequest().body(Problems.validation(errors));
    }

    /** Framework-raised 4xx (unreadable JSON, bad type, missing header...): add our code to Spring's problem. */
    @Override
    protected ResponseEntity<Object> createResponseEntity(Object body, HttpHeaders headers, HttpStatusCode status,
                                                          WebRequest request) {
        if (body instanceof ProblemDetail problem
                && (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {
            HttpStatus resolved = HttpStatus.resolve(status.value());
            String code = resolved == null ? "ERROR" : resolved.name();
            ProblemDetail enriched = Problems.of(resolved == null ? HttpStatus.BAD_REQUEST : resolved, code,
                    problem.getTitle(), problem.getDetail());
            return new ResponseEntity<>(enriched, headers, status);
        }
        return super.createResponseEntity(body, headers, status, request);
    }

    private static HttpStatus statusFor(DomainException ex) {
        if (ex instanceof ResourceNotFoundException) {
            return HttpStatus.NOT_FOUND;
        }
        if (ex instanceof ActionForbiddenException) {
            return HttpStatus.FORBIDDEN;
        }
        if (ex instanceof DomainConflictException) {
            return HttpStatus.CONFLICT;
        }
        if (ex instanceof DomainRuleViolationException) {
            return HttpStatus.UNPROCESSABLE_ENTITY;
        }
        return HttpStatus.BAD_REQUEST;
    }

    private static String titleFor(HttpStatus status) {
        return switch (status) {
            case NOT_FOUND -> "Not found";
            case FORBIDDEN -> "Forbidden";
            case CONFLICT -> "Conflict with current state";
            case UNPROCESSABLE_ENTITY -> "Business rule violated";
            default -> status.getReasonPhrase();
        };
    }

    private static String leaf(String path) {
        int dot = path.lastIndexOf('.');
        return dot < 0 ? path : path.substring(dot + 1);
    }
}
