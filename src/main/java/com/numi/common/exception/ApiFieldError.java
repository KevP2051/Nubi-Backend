package com.numi.common.exception;

/**
 * Un fallo de validación concreto, para el array {@code errors} del ProblemDetail.
 *
 * @param field   ruta del campo tal como la envió el cliente (ej. "items[0].amount")
 * @param message qué está mal, en lenguaje del usuario
 */
public record ApiFieldError(String field, String message) {
}
