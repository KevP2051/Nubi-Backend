package com.numi.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

import java.time.Instant;
import java.util.Optional;

@Configuration
@EnableJpaAuditing(dateTimeProviderRef = "utcDateTimeProvider")
public class JpaAuditingConfig {

    // Fuerza UTC; sin esto la zona depende de dónde corra el contenedor.
    @Bean
    DateTimeProvider utcDateTimeProvider() {
        return () -> Optional.of(Instant.now());
    }
}
