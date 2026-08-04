package com.numi.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

// allowedOrigins: nunca "*", allowCredentials lo rechaza.
@ConfigurationProperties(prefix = "numi.cors")
public record CorsProperties(List<String> allowedOrigins) {
}
