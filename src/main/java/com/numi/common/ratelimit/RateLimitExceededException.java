package com.numi.common.ratelimit;

import com.numi.common.exception.ApiException;
import com.numi.common.exception.ErrorCode;
import lombok.Getter;

import java.time.Duration;

// La lanzan los servicios para el límite por email; el de IP lo resuelve RateLimitFilter directamente.
@Getter
public class RateLimitExceededException extends ApiException {

    private final transient Duration retryAfter;

    public RateLimitExceededException(Duration retryAfter) {
        super(ErrorCode.RATE_LIMIT_EXCEEDED,
                "Demasiados intentos. Vuelve a probar en %d segundos."
                        .formatted(Math.max(1, retryAfter.toSeconds())));
        this.retryAfter = retryAfter;
    }
}
