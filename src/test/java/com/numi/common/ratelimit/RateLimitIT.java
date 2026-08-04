package com.numi.common.ratelimit;

import com.numi.TestcontainersConfiguration;
import com.numi.modules.user.repository.UserRepository;
import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Rate limiting contra un Redis real: reactiva numi.rate-limit.enabled y baja los límites/ventanas para no esperar 15 minutos. */
@SpringBootTest(properties = {
        "numi.rate-limit.enabled=true",
        "numi.rate-limit.login.capacity=3",
        "numi.rate-limit.login.window=PT10S",
        // más laxo que el de cuenta, para que los tests distingan cuál de los dos saltó
        "numi.rate-limit.login-per-ip.capacity=10",
        "numi.rate-limit.login-per-ip.window=PT10S",
        "numi.rate-limit.register.capacity=2",
        "numi.rate-limit.register.window=PT10S",
        "numi.rate-limit.password-reset.capacity=2",
        "numi.rate-limit.password-reset.window=PT10S"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class RateLimitIT {

    private static final String LOGIN = "/api/v1/auth/login";
    private static final String REGISTER = "/api/v1/auth/register";
    private static final String FORGOT = "/api/v1/auth/forgot-password";
    private static final String PASSWORD = "unaClaveSegura123";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private RedisClient redisClient;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();

        // los buckets de Redis sobreviven entre tests si no se limpian
        try (StatefulRedisConnection<String, String> conn = redisClient.connect()) {
            conn.sync().flushall();
        }
    }

    @Nested
    @DisplayName("Límite en /login")
    class LoginLimit {

        @Test
        @DisplayName("tras N intentos fallidos, corta con 429")
        void blocksAfterTooManyAttempts() throws Exception {
            register("kevin@numi.app");

            for (int i = 1; i <= 3; i++) {
                mockMvc.perform(login("kevin@numi.app", "claveIncorrecta"))
                        .andExpect(status().isUnauthorized());
            }

            // el cuarto ya no llega ni a comprobar la contraseña
            mockMvc.perform(login("kevin@numi.app", "claveIncorrecta"))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"))
                    .andExpect(header().exists("Retry-After"));
        }

        @Test
        @DisplayName("el 429 llega aunque la contraseña sea CORRECTA")
        void blocksEvenWithValidCredentials() throws Exception {
            register("kevin@numi.app");

            for (int i = 1; i <= 3; i++) {
                mockMvc.perform(login("kevin@numi.app", "claveIncorrecta"))
                        .andExpect(status().isUnauthorized());
            }

            mockMvc.perform(login("kevin@numi.app", PASSWORD))
                    .andExpect(status().isTooManyRequests());
        }

        @Test
        @DisplayName("Retry-After dice cuánto esperar, y es coherente con la ventana")
        void retryAfterIsUseful() throws Exception {
            register("kevin@numi.app");
            exhaustLoginLimit("kevin@numi.app");

            String retryAfter = mockMvc.perform(login("kevin@numi.app", "x"))
                    .andExpect(status().isTooManyRequests())
                    .andReturn().getResponse().getHeader("Retry-After");

            long seconds = Long.parseLong(retryAfter);
            assertThat(seconds).isBetween(1L, 10L);
        }

        @Test
        @DisplayName("las cabeceras X-RateLimit reflejan el cupo de la IP")
        void exposesRemainingHeaders() throws Exception {
            register("kevin@numi.app");

            // las emite el filtro, que solo ve la IP (10), no la cuenta (3)
            mockMvc.perform(login("kevin@numi.app", "claveIncorrecta").with(remoteAddr("10.7.7.7")))
                    .andExpect(header().string("X-RateLimit-Limit", "10"))
                    .andExpect(header().string("X-RateLimit-Remaining", "9"));
        }

        @Test
        @DisplayName("el límite por EMAIL protege una cuenta aunque cambie la IP")
        void emailLimitSurvivesIpChange() throws Exception {
            register("victima@numi.app");

            for (int i = 1; i <= 3; i++) {
                mockMvc.perform(login("victima@numi.app", "claveIncorrecta")
                                .with(remoteAddr("10.0.0." + i)))
                        .andExpect(status().isUnauthorized());
            }

            mockMvc.perform(login("victima@numi.app", "claveIncorrecta")
                            .with(remoteAddr("10.0.0.99")))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));
        }

        @Test
        @DisplayName("el límite por email no distingue mayúsculas")
        void emailLimitIsCaseInsensitive() throws Exception {
            register("kevin@numi.app");

            mockMvc.perform(login("kevin@numi.app", "x").with(remoteAddr("10.0.1.1")))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(login("KEVIN@NUMI.APP", "x").with(remoteAddr("10.0.1.2")))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(login("Kevin@Numi.App", "x").with(remoteAddr("10.0.1.3")))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(login("kEvIn@nUmI.aPp", "x").with(remoteAddr("10.0.1.4")))
                    .andExpect(status().isTooManyRequests());
        }

        @Test
        @DisplayName("un usuario NO bloquea a otro")
        void limitIsPerIdentity() throws Exception {
            register("kevin@numi.app");
            register("otra@numi.app");

            exhaustLoginLimit("kevin@numi.app");

            mockMvc.perform(login("otra@numi.app", PASSWORD).with(remoteAddr("10.0.2.1")))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("agotar una cuenta NO bloquea a otra desde la MISMA IP (oficina con NAT)")
        void oneAccountDoesNotBlockAnotherFromSameIp() throws Exception {
            register("torpe@numi.app");
            register("companero@numi.app");

            String sharedIp = "10.5.5.5";

            for (int i = 1; i <= 3; i++) {
                mockMvc.perform(login("torpe@numi.app", "claveIncorrecta").with(remoteAddr(sharedIp)))
                        .andExpect(status().isUnauthorized());
            }
            mockMvc.perform(login("torpe@numi.app", "x").with(remoteAddr(sharedIp)))
                    .andExpect(status().isTooManyRequests());

            // razón de que el cupo de IP sea más laxo que el de cuenta: con ambos a 3, un despistado dejaría fuera a toda la oficina
            mockMvc.perform(login("companero@numi.app", PASSWORD).with(remoteAddr(sharedIp)))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("pero el cupo de IP sí frena un barrido masivo desde una máquina")
        void ipLimitStopsPasswordSpraying() throws Exception {
            String attackerIp = "10.6.6.6";

            // password spraying: un solo intento por cuenta, el límite por email no lo ve
            for (int i = 0; i < 10; i++) {
                mockMvc.perform(login("objetivo-%d@numi.app".formatted(i), "Password123")
                                .with(remoteAddr(attackerIp)))
                        .andExpect(status().isUnauthorized());
            }

            mockMvc.perform(login("objetivo-99@numi.app", "Password123").with(remoteAddr(attackerIp)))
                    .andExpect(status().isTooManyRequests());
        }
    }

    @Nested
    @DisplayName("Otros endpoints")
    class OtherEndpoints {

        @Test
        @DisplayName("/register frena la creación masiva de cuentas")
        void limitsRegistration() throws Exception {
            mockMvc.perform(registerRequest("a@numi.app")).andExpect(status().isCreated());
            mockMvc.perform(registerRequest("b@numi.app")).andExpect(status().isCreated());

            mockMvc.perform(registerRequest("c@numi.app"))
                    .andExpect(status().isTooManyRequests());
        }

        @Test
        @DisplayName("/forgot-password frena el spam a un buzón ajeno")
        void limitsPasswordReset() throws Exception {
            register("victima@numi.app");

            mockMvc.perform(forgot("victima@numi.app")).andExpect(status().isOk());
            mockMvc.perform(forgot("victima@numi.app")).andExpect(status().isOk());

            mockMvc.perform(forgot("victima@numi.app"))
                    .andExpect(status().isTooManyRequests());
        }

        @Test
        @DisplayName("/forgot-password sigue sin revelar qué emails existen, ni con el límite")
        void rateLimitDoesNotLeakAccountExistence() throws Exception {
            register("existe@numi.app");

            String real = mockMvc.perform(forgot("existe@numi.app").with(remoteAddr("10.1.0.1")))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            String fake = mockMvc.perform(forgot("noexiste@numi.app").with(remoteAddr("10.1.0.2")))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            // si el email inexistente no consumiera cupo, medir cuándo llega el 429 revelaría qué cuentas existen
            assertThat(real).isEqualTo(fake);
        }

        @Test
        @DisplayName("los cupos son independientes entre endpoints")
        void scopesAreIndependent() throws Exception {
            register("kevin@numi.app");
            exhaustLoginLimit("kevin@numi.app");

            mockMvc.perform(registerRequest("nueva@numi.app"))
                    .andExpect(status().isCreated());
        }

        @Test
        @DisplayName("los endpoints no limitados no se ven afectados")
        void unlimitedEndpointsAreUntouched() throws Exception {
            String token = registerAndGetToken("kevin@numi.app");

            for (int i = 0; i < 20; i++) {
                mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .get("/api/v1/users/me")
                                .header("Authorization", "Bearer " + token))
                        .andExpect(status().isOk());
            }
        }
    }

    /** Falsea la IP de origen; MockMvc usa 127.0.0.1 por defecto y todos los tests compartirían cupo. */
    private static org.springframework.test.web.servlet.request.RequestPostProcessor remoteAddr(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder login(
            String email, String password) {
        return post(LOGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email, "password", password)));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder registerRequest(String email) {
        return post(REGISTER)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email, "password", PASSWORD, "fullName", "Persona")));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder forgot(String email) {
        return post(FORGOT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email)));
    }

    /** Crea un usuario saltándose el límite de /register: cada llamada usa una IP distinta. */
    private void register(String email) throws Exception {
        mockMvc.perform(registerRequest(email).with(remoteAddr(randomIp())))
                .andExpect(status().isCreated());
    }

    private String registerAndGetToken(String email) throws Exception {
        String body = mockMvc.perform(registerRequest(email).with(remoteAddr(randomIp())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("accessToken").asString();
    }

    /** Gasta el cupo de login de un email desde una IP fija. */
    private void exhaustLoginLimit(String email) throws Exception {
        for (int i = 1; i <= 3; i++) {
            mockMvc.perform(login(email, "claveIncorrecta").with(remoteAddr("10.9.9.9")))
                    .andExpect(status().isUnauthorized());
        }
    }

    private String randomIp() {
        return "192.168.%d.%d".formatted(
                (int) (Math.random() * 254) + 1, (int) (Math.random() * 254) + 1);
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }
}
