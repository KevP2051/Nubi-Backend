package com.numi.modules.auth.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "numi.jwt")
public record JwtProperties(

        @NotBlank(message = "numi.jwt.secret es obligatorio (variable de entorno JWT_SECRET)")
        String secret,

        @NotNull(message = "numi.jwt.access-ttl es obligatorio")
        Duration accessTtl,

        @NotNull(message = "numi.jwt.refresh-ttl es obligatorio")
        Duration refreshTtl,

        @NotBlank(message = "numi.jwt.issuer es obligatorio")
        String issuer
) {
}
