package com.numi.modules.auth.security;

import com.numi.common.exception.ApiException;
import com.numi.common.exception.ErrorCode;

public class InvalidTokenException extends ApiException {

    public InvalidTokenException(ErrorCode errorCode, String message) {
        super(errorCode, message);
    }

    public static InvalidTokenException expired() {
        return new InvalidTokenException(ErrorCode.TOKEN_EXPIRED, "El token de acceso ha expirado");
    }

    public static InvalidTokenException invalid(String reason) {
        return new InvalidTokenException(ErrorCode.TOKEN_INVALID, reason);
    }
}
