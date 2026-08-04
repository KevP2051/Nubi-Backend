package com.numi.common.exception;

import org.springframework.http.ProblemDetail;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Fábrica única de respuestas de error (RFC 7807), usada también fuera del @RestControllerAdvice. */
public final class ProblemDetails {

    private static final String TYPE_BASE = "https://numi.app/errors/";

    private ProblemDetails() {
    }

    public static ProblemDetail of(ErrorCode code, String detail, String instance) {
        return of(code, detail, instance, null, null);
    }

    public static ProblemDetail of(ErrorCode code, String detail, String instance, List<ApiFieldError> errors) {
        return of(code, detail, instance, errors, null);
    }

    public static ProblemDetail of(ErrorCode code,
                                   String detail,
                                   String instance,
                                   List<ApiFieldError> errors,
                                   String traceId) {

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.getStatus(), detail);
        problem.setTitle(code.getTitle());
        problem.setType(URI.create(TYPE_BASE + code.slug()));

        if (instance != null) {
            problem.setProperty("instance", instance);
        }
        problem.setProperty("code", code.name());
        problem.setProperty("timestamp", Instant.now());

        if (errors != null && !errors.isEmpty()) {
            problem.setProperty("errors", errors);
        }
        if (traceId != null) {
            problem.setProperty("traceId", traceId);
        }
        return problem;
    }

    public static String newTraceId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
