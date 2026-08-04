package com.numi.common.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;


@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    // ---------- 400 ----------
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Datos de entrada inválidos"),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "Petición mal formada"),

    // ---------- 401 ----------
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Autenticación requerida"),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Credenciales inválidas"),
    TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "Token expirado"),
    TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "Token inválido"),

    // ---------- 403 ----------
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "Acceso denegado"),

    // ---------- 404 ----------
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "Recurso no encontrado"),

    // ---------- 405 / 406 / 415 ----------
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "Método no permitido"),
    NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "Formato de respuesta no soportado"),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Formato de petición no soportado"),

    // ---------- 409 ----------
    RESOURCE_CONFLICT(HttpStatus.CONFLICT, "Conflicto con el estado actual"),
    EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "El email ya está registrado"),

    // ---------- 422 ----------
    BUSINESS_RULE_VIOLATION(HttpStatus.UNPROCESSABLE_CONTENT, "Regla de negocio violada"),

    // ---------- 429 ----------
    RATE_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "Demasiadas peticiones"),

    // ---------- 500 ----------
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Error interno");

    private final HttpStatus status;
    private final String title;

    public String slug() {
        return name().toLowerCase().replace('_', '-');
    }

    public static ErrorCode fromStatus(int status) {
        return switch (status) {
            case 400 -> MALFORMED_REQUEST;
            case 401 -> UNAUTHENTICATED;
            case 403 -> ACCESS_DENIED;
            case 404 -> RESOURCE_NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            case 406 -> NOT_ACCEPTABLE;
            case 409 -> RESOURCE_CONFLICT;
            case 415 -> UNSUPPORTED_MEDIA_TYPE;
            case 422 -> BUSINESS_RULE_VIOLATION;
            case 429 -> RATE_LIMIT_EXCEEDED;
            default -> INTERNAL_ERROR;
        };
    }
}
