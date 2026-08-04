package com.numi.common.exception;

/** Recurso inexistente, o de otro usuario — mismo error hacia fuera para no revelar cuál. */
public class ResourceNotFoundException extends ApiException {

    public ResourceNotFoundException(String message) {
        super(ErrorCode.RESOURCE_NOT_FOUND, message);
    }

    /** Ej.: of("Categoría", id) -> "Categoría no encontrada: 3f2a..." */
    public static ResourceNotFoundException of(String resource, Object id) {
        return new ResourceNotFoundException("%s no encontrado: %s".formatted(resource, id));
    }
}
