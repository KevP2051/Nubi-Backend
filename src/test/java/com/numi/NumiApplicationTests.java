package com.numi;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** Smoke test: Flyway migra contra un Postgres real y el contexto entero se resuelve. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class NumiApplicationTests {

    @Test
    @DisplayName("el contexto arranca y Flyway migra contra Postgres 18")
    void contextLoads() {
        // sin aserciones: el fallo sería una excepción al levantar el contexto
    }
}
