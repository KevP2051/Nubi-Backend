package com.numi;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Public: la importan los tests de todos los módulos, no solo los de este paquete. */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    /** Puerto por defecto de Redis dentro del contenedor. */
    public static final int REDIS_PORT = 6379;

    /** Misma imagen que docker-compose, no 'latest': PG 18 trae uuidv7() que usan las migraciones; H2 no reproduce jsonb ni índices parciales. */
    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));
    }

    /** GenericContainer, no @ServiceConnection: Testcontainers 2.x no trae módulo de Redis. */
    @Bean
    GenericContainer<?> redisContainer() {
        return new GenericContainer<>(DockerImageName.parse("redis:8-alpine"))
                .withExposedPorts(REDIS_PORT);
    }

    /** DynamicPropertyRegistrar, no @DynamicPropertySource: así el contenedor se inyecta en vez de ser un campo estático. */
    @Bean
    DynamicPropertyRegistrar redisProperties(GenericContainer<?> redisContainer) {
        return registry -> {
            registry.add("numi.rate-limit.redis.host", redisContainer::getHost);
            registry.add("numi.rate-limit.redis.port", () -> redisContainer.getMappedPort(REDIS_PORT));
        };
    }
}
