package com.numi.common.exception;


public class ConflictException extends ApiException {

    public ConflictException(String message) {
        super(ErrorCode.RESOURCE_CONFLICT, message);
    }

    public ConflictException(ErrorCode errorCode, String message) {
        super(errorCode, message);
    }
}
