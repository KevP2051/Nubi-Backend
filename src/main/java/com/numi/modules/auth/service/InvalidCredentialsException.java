package com.numi.modules.auth.service;

import com.numi.common.exception.ApiException;
import com.numi.common.exception.ErrorCode;

public class InvalidCredentialsException extends ApiException {

    public InvalidCredentialsException() {
        super(ErrorCode.INVALID_CREDENTIALS, "Email o contraseña incorrectos");
    }

    public InvalidCredentialsException(String message) {
        super(ErrorCode.INVALID_CREDENTIALS, message);
    }
}
