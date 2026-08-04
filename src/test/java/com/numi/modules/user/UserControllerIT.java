package com.numi.modules.user;

import com.numi.TestcontainersConfiguration;
import com.numi.modules.user.entity.Theme;
import com.numi.modules.user.entity.WeekStartDay;
import com.numi.modules.user.repository.UserRepository;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class UserControllerIT {

    private static final String ME = "/api/v1/users/me";
    private static final String PREFERENCES = "/api/v1/users/me/preferences";
    private static final String REGISTER = "/api/v1/auth/register";

    private static final String EMAIL = "kevin@numi.app";
    private static final String PASSWORD = "unaClaveSegura123";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;

    private String token;

    @BeforeEach
    void setUp() throws Exception {
        userRepository.deleteAll();
        token = registerAndGetToken(EMAIL, "Kevin Poveda");
    }

    // ============================================================
    //  Perfil
    // ============================================================

    @Nested
    @DisplayName("GET /users/me")
    class GetProfile {

        @Test
        @DisplayName("sin token -> 401")
        void requiresAuthentication() throws Exception {
            mockMvc.perform(get(ME))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }

        @Test
        @DisplayName("devuelve el perfil del dueño del token")
        void returnsProfile() throws Exception {
            mockMvc.perform(get(ME).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.email").value(EMAIL))
                    .andExpect(jsonPath("$.fullName").value("Kevin Poveda"))
                    .andExpect(jsonPath("$.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.id").isNotEmpty())
                    .andExpect(jsonPath("$.createdAt").isNotEmpty());
        }

        @Test
        @DisplayName("no filtra el hash de la contraseña")
        void neverLeaksPasswordHash() throws Exception {
            String body = mockMvc.perform(get(ME).header("Authorization", "Bearer " + token))
                    .andReturn().getResponse().getContentAsString();

            assertThat(body)
                    .doesNotContain("passwordHash")
                    .doesNotContain("$2a$");   // prefijo de todo hash BCrypt
        }

        @Test
        @DisplayName("cada token devuelve SU perfil, no el de otro")
        void isolatesUsers() throws Exception {
            String otherToken = registerAndGetToken("otra@numi.app", "Otra Persona");

            mockMvc.perform(get(ME).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.email").value(EMAIL));

            mockMvc.perform(get(ME).header("Authorization", "Bearer " + otherToken))
                    .andExpect(jsonPath("$.email").value("otra@numi.app"));
        }

        @Test
        @DisplayName("lastLoginAt es null justo tras registrarse")
        void lastLoginIsNullAfterRegister() throws Exception {
            mockMvc.perform(get(ME).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.lastLoginAt").doesNotExist());
        }
    }

    // ============================================================
    //  Actualizar perfil
    // ============================================================

    @Nested
    @DisplayName("PATCH /users/me")
    class UpdateProfile {

        @Test
        @DisplayName("sin token -> 401")
        void requiresAuthentication() throws Exception {
            mockMvc.perform(patch(ME)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("fullName", "Nuevo Nombre"))))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("actualiza el nombre y lo persiste")
        void updatesFullName() throws Exception {
            mockMvc.perform(patch(ME)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("fullName", "Kevin P. Jiménez"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.fullName").value("Kevin P. Jiménez"));

            assertThat(userRepository.findByEmailIgnoringCase(EMAIL).orElseThrow().getFullName())
                    .isEqualTo("Kevin P. Jiménez");
        }

        @Test
        @DisplayName("recorta los espacios sobrantes")
        void trimsWhitespace() throws Exception {
            mockMvc.perform(patch(ME)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("fullName", "   Kevin Poveda   "))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.fullName").value("Kevin Poveda"));
        }

        @Test
        @DisplayName("nombre vacío -> 400")
        void rejectsBlankName() throws Exception {
            mockMvc.perform(patch(ME)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("fullName", "   "))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("fullName"));
        }

        @Test
        @DisplayName("mandar 'email' en el cuerpo NO cambia el email")
        void ignoresEmailInPayload() throws Exception {
            // El DTO no tiene campo email y fail-on-unknown-properties está
            // desactivado, así que Jackson lo descarta en silencio. Este test fija
            // esa conducta: si algún día alguien añade email a UpdateUserRequest,
            // esto se pone rojo y obliga a pensar en el flujo de verificación.
            Map<String, Object> payload = new HashMap<>();
            payload.put("fullName", "Kevin Poveda");
            payload.put("email", "secuestrada@atacante.com");

            mockMvc.perform(patch(ME)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(payload)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.email").value(EMAIL));

            assertThat(userRepository.findByEmailIgnoringCase("secuestrada@atacante.com")).isEmpty();
        }
    }

    // ============================================================
    //  Configuración
    // ============================================================

    @Nested
    @DisplayName("GET /users/me/preferences")
    class GetPreferences {

        @Test
        @DisplayName("sin token -> 401")
        void requiresAuthentication() throws Exception {
            mockMvc.perform(get(PREFERENCES))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("devuelve los valores por defecto del registro")
        void returnsDefaults() throws Exception {
            mockMvc.perform(get(PREFERENCES).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.currency").value("COP"))
                    .andExpect(jsonPath("$.locale").value("es-CO"))
                    .andExpect(jsonPath("$.timezone").value("America/Bogota"))
                    .andExpect(jsonPath("$.weekStartDay").value("MONDAY"))
                    .andExpect(jsonPath("$.monthStartDay").value(1))
                    .andExpect(jsonPath("$.theme").value("SYSTEM"));
        }
    }

    @Nested
    @DisplayName("PUT /users/me/preferences")
    class UpdatePreferences {

        @Test
        @DisplayName("reemplaza la configuración y la persiste")
        void replacesPreferences() throws Exception {
            mockMvc.perform(put(PREFERENCES)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(preferences("USD", "en-US", "Europe/Madrid", "SUNDAY", 15, "DARK"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.currency").value("USD"))
                    .andExpect(jsonPath("$.timezone").value("Europe/Madrid"))
                    .andExpect(jsonPath("$.weekStartDay").value("SUNDAY"))
                    .andExpect(jsonPath("$.monthStartDay").value(15))
                    .andExpect(jsonPath("$.theme").value("DARK"));

            mockMvc.perform(get(PREFERENCES).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.currency").value("USD"))
                    .andExpect(jsonPath("$.monthStartDay").value(15));
        }

        @Test
        @DisplayName("zona horaria inventada -> 400, no 500 en el dashboard")
        void rejectsUnknownTimezone() throws Exception {
            mockMvc.perform(put(PREFERENCES)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(preferences("COP", "es-CO", "Marte/Olympus", "MONDAY", 1, "SYSTEM"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("timezone"));
        }

        @Test
        @DisplayName("un offset crudo tampoco vale como zona horaria")
        void rejectsRawOffsetAsTimezone() throws Exception {
            // ZoneId.of("+05:00") es válido para la JVM, pero no tiene reglas de
            // horario de verano: "esta semana" se desviaría media parte del año.
            mockMvc.perform(put(PREFERENCES)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(preferences("COP", "es-CO", "+05:00", "MONDAY", 1, "SYSTEM"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("timezone"));
        }

        @Test
        @DisplayName("divisa que no es ISO 4217 -> 400 aunque cumpla el patrón")
        void rejectsUnknownCurrency() throws Exception {
            // "XYZ" pasaría el CHECK ^[A-Z]{3}$ de la BD.
            mockMvc.perform(put(PREFERENCES)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(preferences("XYZ", "es-CO", "America/Bogota", "MONDAY", 1, "SYSTEM"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("currency"));
        }

        @Test
        @DisplayName("monthStartDay 30 -> 400 (febrero no lo tiene)")
        void rejectsMonthStartDayBeyond28() throws Exception {
            mockMvc.perform(put(PREFERENCES)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(preferences("COP", "es-CO", "America/Bogota", "MONDAY", 30, "SYSTEM"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("monthStartDay"));
        }

        @Test
        @DisplayName("PUT con campos ausentes -> 400 (no es PATCH)")
        void rejectsPartialPayload() throws Exception {
            mockMvc.perform(put(PREFERENCES)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("currency", "USD"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }

        @Test
        @DisplayName("enum inexistente -> 400 MALFORMED_REQUEST, sin filtrar clases internas")
        void rejectsUnknownEnumValue() throws Exception {
            String body = mockMvc.perform(put(PREFERENCES)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(preferences("COP", "es-CO", "America/Bogota", "MONDAY", 1, "NEON"))))
                    .andExpect(status().isBadRequest())
                    .andReturn().getResponse().getContentAsString();

            assertThat(body).doesNotContain("com.numi");   // el mensaje de Jackson no sale al cliente
        }

        @Test
        @DisplayName("cambiar la configuración de uno no toca la del otro")
        void isolatesUsers() throws Exception {
            String otherToken = registerAndGetToken("otra@numi.app", "Otra Persona");

            mockMvc.perform(put(PREFERENCES)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(preferences("USD", "en-US", "Europe/Madrid", "SUNDAY", 15, "DARK"))))
                    .andExpect(status().isOk());

            mockMvc.perform(get(PREFERENCES).header("Authorization", "Bearer " + otherToken))
                    .andExpect(jsonPath("$.currency").value("COP"))
                    .andExpect(jsonPath("$.timezone").value("America/Bogota"));
        }
    }

    // ============================================================
    //  Utilidades
    // ============================================================

    private String registerAndGetToken(String email, String fullName) throws Exception {
        String body = mockMvc.perform(post(REGISTER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", PASSWORD, "fullName", fullName))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        JsonNode node = objectMapper.readTree(body);
        return node.get("accessToken").asString();
    }

    private Map<String, Object> preferences(String currency, String locale, String timezone,
                                            String weekStartDay, int monthStartDay, String theme) {
        Map<String, Object> map = new HashMap<>();
        map.put("currency", currency);
        map.put("locale", locale);
        map.put("timezone", timezone);
        map.put("weekStartDay", weekStartDay);
        map.put("monthStartDay", monthStartDay);
        map.put("theme", theme);
        return map;
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }

    @SuppressWarnings("unused")
    private void referenceEnumsSoRenamesBreakCompilation() {
        // Los tests usan los enums como String en el JSON. Esto los ancla: si
        // alguien renombra Theme.DARK o WeekStartDay.SUNDAY, falla la compilación
        // en vez de fallar un assert por un motivo que no se entiende.
        assertThat(Theme.DARK.name()).isEqualTo("DARK");
        assertThat(WeekStartDay.SUNDAY.name()).isEqualTo("SUNDAY");
    }
}
