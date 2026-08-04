package com.numi.modules.auth;

import com.numi.TestcontainersConfiguration;
import com.numi.infrastructure.mail.EmailSender;
import com.numi.modules.auth.repository.RefreshTokenRepository;
import com.numi.modules.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sin @Transactional: la rotación de refresh tokens y la detección de reuso necesitan escrituras realmente confirmadas. */
@SpringBootTest(properties = "numi.mail.provider=test")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, AuthControllerIT.RecordingMailConfig.class})
@ActiveProfiles("test")
class AuthControllerIT {

    private static final String REGISTER = "/api/v1/auth/register";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String REFRESH = "/api/v1/auth/refresh";
    private static final String LOGOUT = "/api/v1/auth/logout";
    private static final String CHANGE_PASSWORD = "/api/v1/auth/change-password";
    private static final String FORGOT = "/api/v1/auth/forgot-password";
    private static final String RESET = "/api/v1/auth/reset-password";

    private static final String EMAIL = "kevin@numi.app";
    private static final String PASSWORD = "unaClaveSegura123";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private RefreshTokenRepository refreshTokenRepository;
    @Autowired
    private RecordingEmailSender emailSender;

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
        emailSender.clear();
    }

    @Nested
    @DisplayName("POST /auth/register")
    class Register {

        @Test
        @DisplayName("crea la cuenta y devuelve el par de tokens")
        void registersAndReturnsTokens() throws Exception {
            mockMvc.perform(post(REGISTER)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(registerBody(EMAIL, PASSWORD, "Kevin Poveda")))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.accessToken").isNotEmpty())
                    .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                    .andExpect(jsonPath("$.tokenType").value("Bearer"))
                    .andExpect(jsonPath("$.expiresIn").value(900));
        }

        @Test
        @DisplayName("crea también las preferencias por defecto")
        void createsDefaultPreferences() throws Exception {
            register(EMAIL, PASSWORD);

            var user = userRepository.findByEmailIgnoringCase(EMAIL).orElseThrow();
            var prefs = user.getPreferences();

            assertThat(prefs).isNotNull();
            assertThat(prefs.getCurrency()).isEqualTo("COP");
            assertThat(prefs.getTimezone()).isEqualTo("America/Bogota");
            assertThat(prefs.getMonthStartDay()).isEqualTo((short) 1);
        }

        @Test
        @DisplayName("nunca devuelve el hash de la contraseña")
        void neverLeaksPasswordHash() throws Exception {
            String body = mockMvc.perform(post(REGISTER)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(registerBody(EMAIL, PASSWORD, "Kevin")))
                    .andReturn().getResponse().getContentAsString();

            assertThat(body).doesNotContain("$2a$", "passwordHash", "password");
        }

        @Test
        @DisplayName("email duplicado -> 409 EMAIL_ALREADY_EXISTS")
        void rejectsDuplicateEmail() throws Exception {
            register(EMAIL, PASSWORD);

            mockMvc.perform(post(REGISTER)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(registerBody(EMAIL, "otraClave456", "Otro")))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));
        }

        @Test
        @DisplayName("el email duplicado se detecta aunque cambie de mayúsculas")
        void rejectsDuplicateEmailIgnoringCase() throws Exception {
            register(EMAIL, PASSWORD);

            mockMvc.perform(post(REGISTER)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(registerBody("KEVIN@NUMI.APP", "otraClave456", "Otro")))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));
        }

        @Test
        @DisplayName("guarda el email normalizado a minúsculas")
        void normalizesEmailToLowercase() throws Exception {
            register("Kevin.Poveda@NUMI.app", PASSWORD);

            assertThat(userRepository.findAll())
                    .singleElement()
                    .extracting(u -> u.getEmail())
                    .isEqualTo("kevin.poveda@numi.app");
        }

        @Test
        @DisplayName("email inválido -> 400 con el campo señalado")
        void rejectsInvalidEmail() throws Exception {
            mockMvc.perform(post(REGISTER)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(registerBody("no-es-un-email", PASSWORD, "Kevin")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("email"));
        }

        @Test
        @DisplayName("contraseña de menos de 8 caracteres -> 400")
        void rejectsShortPassword() throws Exception {
            mockMvc.perform(post(REGISTER)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(registerBody(EMAIL, "corta", "Kevin")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }

        @Test
        @DisplayName("contraseña de más de 72 BYTES -> 400, no 500")
        void rejectsPasswordExceedingBcryptByteLimit() throws Exception {
            // 25 emojis = 100 bytes UTF-8 pero 25 code points: pasaría un @Size(max=72) y reventaría en BCrypt con un 500
            String emojiPassword = "🔒".repeat(25);
            assertThat(emojiPassword.length()).isLessThan(72);
            assertThat(emojiPassword.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isGreaterThan(72);

            mockMvc.perform(post(REGISTER)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(registerBody(EMAIL, emojiPassword, "Kevin")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("password"));
        }
    }

    @Nested
    @DisplayName("POST /auth/login")
    class Login {

        @Test
        @DisplayName("credenciales correctas -> 200 con tokens")
        void loginsWithValidCredentials() throws Exception {
            register(EMAIL, PASSWORD);

            mockMvc.perform(post(LOGIN)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody(EMAIL, PASSWORD)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.accessToken").isNotEmpty())
                    .andExpect(jsonPath("$.refreshToken").isNotEmpty());
        }

        @Test
        @DisplayName("el email no distingue mayúsculas")
        void loginIsCaseInsensitiveOnEmail() throws Exception {
            register(EMAIL, PASSWORD);

            mockMvc.perform(post(LOGIN)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody("KEVIN@NUMI.APP", PASSWORD)))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("registra la fecha de último acceso")
        void recordsLastLogin() throws Exception {
            register(EMAIL, PASSWORD);
            assertThat(userRepository.findByEmailIgnoringCase(EMAIL).orElseThrow().getLastLoginAt()).isNull();

            login(EMAIL, PASSWORD);

            assertThat(userRepository.findByEmailIgnoringCase(EMAIL).orElseThrow().getLastLoginAt()).isNotNull();
        }

        @Test
        @DisplayName("contraseña incorrecta -> 401 INVALID_CREDENTIALS")
        void rejectsWrongPassword() throws Exception {
            register(EMAIL, PASSWORD);

            mockMvc.perform(post(LOGIN)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody(EMAIL, "claveEquivocada")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        }

        @Test
        @DisplayName("un email inexistente responde EXACTAMENTE igual que una contraseña mala")
        void doesNotRevealWhetherEmailExists() throws Exception {
            register(EMAIL, PASSWORD);

            String wrongPassword = responseBody(post(LOGIN)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(loginBody(EMAIL, "claveEquivocada")));

            String unknownEmail = responseBody(post(LOGIN)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(loginBody("nadie@numi.app", "claveEquivocada")));

            JsonNode a = objectMapper.readTree(wrongPassword);
            JsonNode b = objectMapper.readTree(unknownEmail);

            assertThat(a.get("code").asString()).isEqualTo(b.get("code").asString());
            assertThat(a.get("detail").asString()).isEqualTo(b.get("detail").asString());
            assertThat(a.get("status").asInt()).isEqualTo(b.get("status").asInt());
        }
    }

    @Nested
    @DisplayName("POST /auth/refresh")
    class Refresh {

        @Test
        @DisplayName("cada refresh devuelve un token distinto y el nuevo sigue sirviendo")
        void rotatesRefreshToken() throws Exception {
            String original = register(EMAIL, PASSWORD).get("refreshToken").asString();

            String rotated = objectMapper.readTree(responseBody(post(REFRESH)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(refreshBody(original))))
                    .get("refreshToken").asString();

            assertThat(rotated).isNotEqualTo(original);

            // orden importa: probar el token viejo antes dispararía la detección de reuso y revocaría también el nuevo
            String rotatedAgain = objectMapper.readTree(responseBody(post(REFRESH)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(refreshBody(rotated))))
                    .get("refreshToken").asString();

            assertThat(rotatedAgain)
                    .isNotEqualTo(rotated)
                    .isNotEqualTo(original);
        }

        @Test
        @DisplayName("token desconocido -> 401 TOKEN_INVALID")
        void rejectsUnknownToken() throws Exception {
            mockMvc.perform(post(REFRESH)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(refreshBody("token-que-nadie-emitio")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
        }

        @Test
        @DisplayName("reusar un refresh ya consumido revoca TODAS las sesiones del usuario")
        void reuseDetectionRevokesEverySession() throws Exception {
            String sessionA = register(EMAIL, PASSWORD).get("refreshToken").asString();
            String sessionB = login(EMAIL, PASSWORD).get("refreshToken").asString();

            String rotatedA = objectMapper.readTree(responseBody(post(REFRESH)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(refreshBody(sessionA))))
                    .get("refreshToken").asString();

            assertThat(refreshTokenRepository.count()).isEqualTo(3);

            mockMvc.perform(post(REFRESH)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(refreshBody(sessionA)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));

            mockMvc.perform(post(REFRESH)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(refreshBody(rotatedA)))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(post(REFRESH)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(refreshBody(sessionB)))
                    .andExpect(status().isUnauthorized());

            assertThat(refreshTokenRepository.findAll())
                    .allSatisfy(token -> assertThat(token.isRevoked()).isTrue());
        }

        @Test
        @DisplayName("en BD nunca se guarda el token en claro")
        void neverStoresRawToken() throws Exception {
            String raw = register(EMAIL, PASSWORD).get("refreshToken").asString();

            assertThat(refreshTokenRepository.findAll())
                    .singleElement()
                    .satisfies(stored -> {
                        assertThat(stored.getTokenHash()).isNotEqualTo(raw);
                        assertThat(stored.getTokenHash()).hasSize(64);   // SHA-256 en hex
                    });
        }
    }

    @Nested
    @DisplayName("POST /auth/change-password")
    class ChangePassword {

        @Test
        @DisplayName("sin autenticar -> 401")
        void requiresAuthentication() throws Exception {
            mockMvc.perform(post(CHANGE_PASSWORD)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(changePasswordBody(PASSWORD, "nuevaClave789")))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("cambia la contraseña y cierra todas las demás sesiones")
        void changesPasswordAndRevokesSessions() throws Exception {
            JsonNode session = register(EMAIL, PASSWORD);
            String accessToken = session.get("accessToken").asString();
            String refreshToken = session.get("refreshToken").asString();

            String renewed = mockMvc.perform(post(CHANGE_PASSWORD)
                            .header("Authorization", "Bearer " + accessToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(changePasswordBody(PASSWORD, "nuevaClave789")))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            // se comprueba antes de tocar el token viejo: reenviar un refresh revocado dispara la detección de reuso
            String newRefresh = objectMapper.readTree(renewed).get("refreshToken").asString();
            mockMvc.perform(post(REFRESH)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(refreshBody(newRefresh)))
                    .andExpect(status().isOk());

            mockMvc.perform(post(LOGIN)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody(EMAIL, PASSWORD)))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(post(LOGIN)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody(EMAIL, "nuevaClave789")))
                    .andExpect(status().isOk());

            mockMvc.perform(post(REFRESH)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(refreshBody(refreshToken)))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("contraseña actual incorrecta -> 401 y no cambia nada")
        void rejectsWrongCurrentPassword() throws Exception {
            String accessToken = register(EMAIL, PASSWORD).get("accessToken").asString();

            mockMvc.perform(post(CHANGE_PASSWORD)
                            .header("Authorization", "Bearer " + accessToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(changePasswordBody("noEsLaActual", "nuevaClave789")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

            mockMvc.perform(post(LOGIN)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody(EMAIL, PASSWORD)))
                    .andExpect(status().isOk());
        }
    }

    @Nested
    @DisplayName("POST /auth/logout")
    class Logout {

        @Test
        @DisplayName("revoca el refresh token indicado")
        void revokesRefreshToken() throws Exception {
            JsonNode session = register(EMAIL, PASSWORD);

            mockMvc.perform(post(LOGOUT)
                            .header("Authorization", "Bearer " + session.get("accessToken").asString())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(refreshBody(session.get("refreshToken").asString())))
                    .andExpect(status().isNoContent());

            mockMvc.perform(post(REFRESH)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(refreshBody(session.get("refreshToken").asString())))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @DisplayName("Recuperación de contraseña")
    class PasswordRecovery {

        @Test
        @DisplayName("un email desconocido responde 200 igual que uno real, y no manda nada")
        void doesNotRevealWhetherEmailExists() throws Exception {
            register(EMAIL, PASSWORD);

            String existing = responseBody(post(FORGOT)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(forgotBody(EMAIL)));

            emailSender.clear();

            String unknown = responseBody(post(FORGOT)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(forgotBody("nadie@numi.app")));

            assertThat(existing).isEqualTo(unknown);
            assertThat(emailSender.sent()).isEmpty();
        }

        @Test
        @DisplayName("flujo completo: pedir código, restablecer y entrar con la nueva")
        void resetsPasswordEndToEnd() throws Exception {
            register(EMAIL, PASSWORD);

            mockMvc.perform(post(FORGOT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(forgotBody(EMAIL)))
                    .andExpect(status().isOk());

            String code = emailSender.lastCode();
            assertThat(code).matches("\\d{6}");

            mockMvc.perform(post(RESET)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(resetBody(EMAIL, code, "claveRecuperada1")))
                    .andExpect(status().isNoContent());

            mockMvc.perform(post(LOGIN)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody(EMAIL, "claveRecuperada1")))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("el código de reset es de un solo uso")
        void resetCodeIsSingleUse() throws Exception {
            register(EMAIL, PASSWORD);
            mockMvc.perform(post(FORGOT).contentType(MediaType.APPLICATION_JSON).content(forgotBody(EMAIL)));
            String code = emailSender.lastCode();

            mockMvc.perform(post(RESET)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(resetBody(EMAIL, code, "claveRecuperada1")))
                    .andExpect(status().isNoContent());

            mockMvc.perform(post(RESET)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(resetBody(EMAIL, code, "otraClaveMas2")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
        }

        @Test
        @DisplayName("pedir el código dos veces invalida el primero")
        void secondRequestInvalidatesTheFirst() throws Exception {
            register(EMAIL, PASSWORD);

            mockMvc.perform(post(FORGOT).contentType(MediaType.APPLICATION_JSON).content(forgotBody(EMAIL)));
            String firstCode = emailSender.lastCode();

            mockMvc.perform(post(FORGOT).contentType(MediaType.APPLICATION_JSON).content(forgotBody(EMAIL)));
            String secondCode = emailSender.lastCode();

            mockMvc.perform(post(RESET)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(resetBody(EMAIL, firstCode, "claveRecuperada1")))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(post(RESET)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(resetBody(EMAIL, secondCode, "claveRecuperada1")))
                    .andExpect(status().isNoContent());
        }

        @Test
        @DisplayName("a los 5 intentos fallidos el código se quema, aunque después se acierte")
        void burnsCodeAfterFiveFailedAttempts() throws Exception {
            register(EMAIL, PASSWORD);
            mockMvc.perform(post(FORGOT).contentType(MediaType.APPLICATION_JSON).content(forgotBody(EMAIL)));
            String realCode = emailSender.lastCode();

            String wrongCode = realCode.equals("000000") ? "999999" : "000000";
            for (int attempt = 1; attempt <= 5; attempt++) {
                mockMvc.perform(post(RESET)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(resetBody(EMAIL, wrongCode, "claveRecuperada1")))
                        .andExpect(status().isUnauthorized());
            }

            mockMvc.perform(post(RESET)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(resetBody(EMAIL, realCode, "claveRecuperada1")))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(post(LOGIN)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody(EMAIL, PASSWORD)))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("el código de una cuenta no sirve para otra")
        void codeIsScopedToItsAccount() throws Exception {
            register(EMAIL, PASSWORD);
            register("otro@numi.app", PASSWORD);

            mockMvc.perform(post(FORGOT).contentType(MediaType.APPLICATION_JSON).content(forgotBody(EMAIL)));
            String victimCode = emailSender.lastCode();

            mockMvc.perform(post(RESET)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(resetBody("otro@numi.app", victimCode, "claveRecuperada1")))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("un email desconocido responde igual que un código equivocado")
        void unknownEmailIsIndistinguishableFromWrongCode() throws Exception {
            register(EMAIL, PASSWORD);
            mockMvc.perform(post(FORGOT).contentType(MediaType.APPLICATION_JSON).content(forgotBody(EMAIL)));

            String wrongCode = responseBody(post(RESET)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(resetBody(EMAIL, "000000", "claveRecuperada1")));

            String unknownEmail = responseBody(post(RESET)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(resetBody("nadie@numi.app", "000000", "claveRecuperada1")));

            assertThat(withoutTimestamp(wrongCode)).isEqualTo(withoutTimestamp(unknownEmail));
        }

        @Test
        @DisplayName("un código que no son 6 dígitos se rechaza antes de mirar la BD")
        void rejectsMalformedCode() throws Exception {
            register(EMAIL, PASSWORD);
            mockMvc.perform(post(FORGOT).contentType(MediaType.APPLICATION_JSON).content(forgotBody(EMAIL)));

            mockMvc.perform(post(RESET)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(resetBody(EMAIL, "12345", "claveRecuperada1")))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("restablecer cierra todas las sesiones abiertas")
        void resetRevokesAllSessions() throws Exception {
            String refreshToken = register(EMAIL, PASSWORD).get("refreshToken").asString();

            mockMvc.perform(post(FORGOT).contentType(MediaType.APPLICATION_JSON).content(forgotBody(EMAIL)));
            mockMvc.perform(post(RESET)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(resetBody(EMAIL, emailSender.lastCode(), "claveRecuperada1")))
                    .andExpect(status().isNoContent());

            mockMvc.perform(post(REFRESH)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(refreshBody(refreshToken)))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    @DisplayName("el access token emitido sirve para rutas protegidas")
    void issuedAccessTokenAuthenticatesRequests() throws Exception {
        String accessToken = register(EMAIL, PASSWORD).get("accessToken").asString();

        // /api/v1/ping no existe: un 404 prueba que pasó el filtro de seguridad
        mockMvc.perform(get("/api/v1/ping").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/ping"))
                .andExpect(status().isUnauthorized());
    }

    private JsonNode register(String email, String password) throws Exception {
        return objectMapper.readTree(responseBody(post(REGISTER)
                .contentType(MediaType.APPLICATION_JSON)
                .content(registerBody(email, password, "Kevin Poveda"))));
    }

    private JsonNode login(String email, String password) throws Exception {
        return objectMapper.readTree(responseBody(post(LOGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginBody(email, password))));
    }

    private String responseBody(org.springframework.test.web.servlet.RequestBuilder request) throws Exception {
        MvcResult result = mockMvc.perform(request).andReturn();
        return result.getResponse().getContentAsString();
    }

    private String registerBody(String email, String password, String fullName) {
        return objectMapper.writeValueAsString(java.util.Map.of(
                "email", email, "password", password, "fullName", fullName));
    }

    private String loginBody(String email, String password) {
        return objectMapper.writeValueAsString(java.util.Map.of("email", email, "password", password));
    }

    private String refreshBody(String token) {
        return objectMapper.writeValueAsString(java.util.Map.of("refreshToken", token));
    }

    private String changePasswordBody(String current, String updated) {
        return objectMapper.writeValueAsString(java.util.Map.of(
                "currentPassword", current, "newPassword", updated));
    }

    private String forgotBody(String email) {
        return objectMapper.writeValueAsString(java.util.Map.of("email", email));
    }

    /** Quita el instante de la respuesta de error, que cambia en cada llamada. */
    private static String withoutTimestamp(String body) {
        return body.replaceAll("\"timestamp\":\"[^\"]*\"", "\"timestamp\":\"\"");
    }

    private String resetBody(String email, String code, String newPassword) {
        return objectMapper.writeValueAsString(java.util.Map.of(
                "email", email, "code", code, "newPassword", newPassword));
    }

    /** Sustituye al LoggingEmailSender; se activa con numi.mail.provider=test. */
    @TestConfiguration
    static class RecordingMailConfig {
        @Bean
        RecordingEmailSender recordingEmailSender() {
            return new RecordingEmailSender();
        }
    }

    static class RecordingEmailSender implements EmailSender {
        private final List<String> codes = new ArrayList<>();

        @Override
        public void sendPasswordResetEmail(String toEmail, String fullName, String resetCode, Duration validFor) {
            codes.add(resetCode);
        }

        @Override
        public void sendWelcomeEmail(String toEmail, String fullName) {
        }

        String lastCode() {
            return codes.isEmpty() ? null : codes.get(codes.size() - 1);
        }

        List<String> sent() {
            return codes;
        }

        void clear() {
            codes.clear();
        }
    }
}
