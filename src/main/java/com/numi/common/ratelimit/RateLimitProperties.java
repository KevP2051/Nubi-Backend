package com.numi.common.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;


@ConfigurationProperties(prefix = "numi.rate-limit")
public record RateLimitProperties(

        boolean enabled,

        boolean trustForwardedFor,

        Policy login,
        Policy loginPerIp,
        Policy register,
        Policy passwordReset
) {

    public record Policy(int capacity, Duration window) {

        public Policy {
            if (capacity < 1) {
                throw new IllegalArgumentException("La capacidad del rate limit debe ser al menos 1");
            }
            if (window == null || window.isZero() || window.isNegative()) {
                throw new IllegalArgumentException("La ventana del rate limit debe ser positiva");
            }
        }
    }

    public RateLimitProperties {
        if (login == null) {
            login = new Policy(5, Duration.ofMinutes(15));
        }
        if (loginPerIp == null) {
            loginPerIp = new Policy(20, Duration.ofMinutes(15));
        }
        if (register == null) {
            register = new Policy(3, Duration.ofHours(1));
        }
        if (passwordReset == null) {
            passwordReset = new Policy(3, Duration.ofHours(1));
        }
    }
}
