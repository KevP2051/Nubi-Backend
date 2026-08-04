package com.numi.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** Vigila que dev y prod no se mezclen; lee el YAML como texto porque cargar prod exigiría Neon, Upstash y Resend reales. */
class EnvironmentSeparationTest {

    private static final String DEV = read("application-dev.yml");
    private static final String PROD = read("application-prod.yml");
    private static final String BASE = read("application.yml");

    @Test
    @DisplayName("el perfil de desarrollo no menciona ningún recurso gestionado")
    void devNeverPointsAtManagedInfrastructure() {
        assertThat(DEV)
                .as("dev debe apuntar solo al stack de docker-compose")
                .doesNotContain("neon.tech")
                .doesNotContain("upstash.io")
                .doesNotContain("rediss://");
    }

    @Test
    @DisplayName("desarrollo habla claro con Postgres y producción por TLS")
    void sslModeIsOppositeInEachProfile() {
        assertThat(DEV).contains("sslmode=disable");
        assertThat(PROD).contains("sslmode=${DB_SSLMODE:require}");
    }

    @Test
    @DisplayName("producción no tiene defaults para las credenciales de la base")
    void prodRequiresRealDatabaseCredentials() {
        assertThat(PROD)
                .contains("${DB_HOST}")
                .contains("${DB_NAME}")
                .contains("${DB_USER}")
                .contains("${DB_PASSWORD}")
                .contains("${REDIS_URL}");

        assertThat(PROD)
                .as("un default en prod significa arrancar contra el recurso equivocado")
                .doesNotContain("${DB_HOST:")
                .doesNotContain("${DB_PASSWORD:")
                .doesNotContain("${REDIS_URL:");
    }

    @Test
    @DisplayName("el fichero común no decide a qué base ni a qué Redis se conecta")
    void baseConfigStaysEnvironmentAgnostic() {
        assertThat(BASE)
                .doesNotContain("jdbc:postgresql://")
                .doesNotContain("${REDIS_HOST")
                .doesNotContain("${REDIS_URL");
    }

    @Test
    @DisplayName("solo producción manda correo de verdad por defecto")
    void onlyProdDefaultsToRealEmail() {
        assertThat(BASE)
                .as("el default de todo lo que no sea prod tiene que ser 'log'")
                .contains("provider: ${MAIL_PROVIDER:log}");
        assertThat(PROD).contains("provider: ${MAIL_PROVIDER:resend}");
    }

    private static String read(String name) {
        try (var in = new ClassPathResource(name).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Falta " + name, e);
        }
    }
}
