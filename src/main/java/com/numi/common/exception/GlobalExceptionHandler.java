package com.numi.common.exception;

import com.numi.common.ratelimit.RateLimitExceededException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.List;

/** Traduce toda excepción a un ProblemDetail (RFC 7807). Fallos de auth los maneja el módulo auth. */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @org.springframework.web.bind.annotation.ExceptionHandler(ApiException.class)
    ResponseEntity<ProblemDetail> handleApiException(ApiException ex, HttpServletRequest request) {
        ErrorCode code = ex.getErrorCode();

        // Un 404 o un 422 son parte del funcionamiento normal: no son ruido de ERROR.
        log.debug("{} en {}: {}", code.name(), request.getRequestURI(), ex.getMessage());

        ProblemDetail problem = ProblemDetails.of(code, ex.getMessage(), request.getRequestURI());
        return ResponseEntity.status(code.getStatus()).body(problem);
    }

    @org.springframework.web.bind.annotation.ExceptionHandler(RateLimitExceededException.class)
    ResponseEntity<ProblemDetail> handleRateLimitExceeded(RateLimitExceededException ex,
                                                          HttpServletRequest request) {
        long retryAfterSeconds = Math.max(1, ex.getRetryAfter().toSeconds());

        log.warn("Rate limit por identidad superado en {}", request.getRequestURI());

        ProblemDetail problem = ProblemDetails.of(
                ErrorCode.RATE_LIMIT_EXCEEDED, ex.getMessage(), request.getRequestURI());
        problem.setProperty("retryAfterSeconds", retryAfterSeconds);

        return ResponseEntity.status(ErrorCode.RATE_LIMIT_EXCEEDED.getStatus())
                .header("Retry-After", String.valueOf(retryAfterSeconds))
                .body(problem);
    }

    /** @Valid sobre el @RequestBody. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers,
                                                                  HttpStatusCode status,
                                                                  WebRequest request) {
        List<ApiFieldError> errors = ex.getBindingResult().getAllErrors().stream()
                .map(error -> error instanceof FieldError fieldError
                        ? new ApiFieldError(fieldError.getField(), fieldError.getDefaultMessage())
                        : new ApiFieldError(error.getObjectName(), error.getDefaultMessage()))
                .toList();

        ProblemDetail problem = ProblemDetails.of(
                ErrorCode.VALIDATION_FAILED,
                "La petición tiene %d campo(s) inválido(s)".formatted(errors.size()),
                path(request),
                errors);

        return ResponseEntity.status(ErrorCode.VALIDATION_FAILED.getStatus()).body(problem);
    }

    /** @Validated sobre @RequestParam / @PathVariable. */
    @org.springframework.web.bind.annotation.ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ProblemDetail> handleConstraintViolation(ConstraintViolationException ex,
                                                            HttpServletRequest request) {
        List<ApiFieldError> errors = ex.getConstraintViolations().stream()
                .map(this::toFieldError)
                .toList();

        ProblemDetail problem = ProblemDetails.of(
                ErrorCode.VALIDATION_FAILED,
                "Parámetros inválidos",
                request.getRequestURI(),
                errors);

        return ResponseEntity.status(ErrorCode.VALIDATION_FAILED.getStatus()).body(problem);
    }

    private ApiFieldError toFieldError(ConstraintViolation<?> violation) {
        String path = violation.getPropertyPath().toString();
        String field = path.contains(".") ? path.substring(path.lastIndexOf('.') + 1) : path;
        return new ApiFieldError(field, violation.getMessage());
    }

    /** JSON roto, tipo incompatible, enum inexistente. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
                                                                  HttpHeaders headers,
                                                                  HttpStatusCode status,
                                                                  WebRequest request) {
        // No se propaga el mensaje de Jackson: revela clases y paquetes internos.
        log.debug("Cuerpo ilegible en {}: {}", path(request), ex.getMessage());

        ProblemDetail problem = ProblemDetails.of(
                ErrorCode.MALFORMED_REQUEST,
                "El cuerpo de la petición no se pudo leer. Revisa que sea JSON válido y que los tipos coincidan.",
                path(request));

        return ResponseEntity.status(ErrorCode.MALFORMED_REQUEST.getStatus()).body(problem);
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(MissingServletRequestParameterException ex,
                                                                          HttpHeaders headers,
                                                                          HttpStatusCode status,
                                                                          WebRequest request) {
        ProblemDetail problem = ProblemDetails.of(
                ErrorCode.VALIDATION_FAILED,
                "Falta el parámetro obligatorio '%s'".formatted(ex.getParameterName()),
                path(request),
                List.of(new ApiFieldError(ex.getParameterName(), "es obligatorio")));

        return ResponseEntity.status(ErrorCode.VALIDATION_FAILED.getStatus()).body(problem);
    }

    /** ?categoryId=abc donde se espera un UUID. */
    @org.springframework.web.bind.annotation.ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemDetail> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
                                                     HttpServletRequest request) {
        String expected = ex.getRequiredType() != null ? ex.getRequiredType().getSimpleName() : "otro tipo";

        ProblemDetail problem = ProblemDetails.of(
                ErrorCode.VALIDATION_FAILED,
                "El parámetro '%s' no tiene el formato esperado".formatted(ex.getName()),
                request.getRequestURI(),
                List.of(new ApiFieldError(ex.getName(), "se esperaba " + expected)));

        return ResponseEntity.status(ErrorCode.VALIDATION_FAILED.getStatus()).body(problem);
    }

    /** Red de seguridad para constraints de BD que el servicio no validó antes. */
    @org.springframework.web.bind.annotation.ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ProblemDetail> handleDataIntegrity(DataIntegrityViolationException ex,
                                                      HttpServletRequest request) {
        String traceId = ProblemDetails.newTraceId();
        log.warn("Violación de integridad [{}] en {}", traceId, request.getRequestURI(), ex);

        ProblemDetail problem = ProblemDetails.of(
                ErrorCode.RESOURCE_CONFLICT,
                "La operación choca con un dato existente.",
                request.getRequestURI(),
                null,
                traceId);

        return ResponseEntity.status(ErrorCode.RESOURCE_CONFLICT.getStatus()).body(problem);
    }

    @Override
    protected ResponseEntity<Object> handleNoResourceFoundException(NoResourceFoundException ex,
                                                                    HttpHeaders headers,
                                                                    HttpStatusCode status,
                                                                    WebRequest request) {
        ProblemDetail problem = ProblemDetails.of(
                ErrorCode.RESOURCE_NOT_FOUND,
                "La ruta solicitada no existe.",
                path(request));

        return ResponseEntity.status(ErrorCode.RESOURCE_NOT_FOUND.getStatus()).body(problem);
    }

    /** Añade code/timestamp a cualquier ProblemDetail que construya el framework (405, 406, 415...). */
    @Override
    protected ResponseEntity<Object> createResponseEntity(Object body,
                                                          HttpHeaders headers,
                                                          HttpStatusCode statusCode,
                                                          WebRequest request) {
        if (body instanceof ProblemDetail problem
                && (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {

            ErrorCode code = ErrorCode.fromStatus(problem.getStatus());
            problem.setProperty("code", code.name());
            problem.setProperty("timestamp", java.time.Instant.now());
            problem.setType(java.net.URI.create("https://numi.app/errors/" + code.slug()));
        }
        return super.createResponseEntity(body, headers, statusCode, request);
    }

    @org.springframework.web.bind.annotation.ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        String traceId = ProblemDetails.newTraceId();

        log.error("Error no controlado [{}] en {} {}", traceId, request.getMethod(), request.getRequestURI(), ex);

        ProblemDetail problem = ProblemDetails.of(
                ErrorCode.INTERNAL_ERROR,
                "Ha ocurrido un error inesperado. Cita el traceId si necesitas soporte.",
                request.getRequestURI(),
                null,
                traceId);

        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.getStatus()).body(problem);
    }

    private String path(WebRequest request) {
        String description = request.getDescription(false);
        return description.startsWith("uri=") ? description.substring(4) : description;
    }
}
