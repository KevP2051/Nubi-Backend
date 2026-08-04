package com.numi.modules.notification;

import com.numi.TestcontainersConfiguration;
import com.numi.modules.notification.entity.NotificationType;
import com.numi.modules.notification.repository.NotificationRepository;
import com.numi.modules.notification.service.NotificationService;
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
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.UUID;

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
class NotificationIT {

    private static final String NOTIFICATIONS = "/api/v1/notifications";
    private static final String REGISTER = "/api/v1/auth/register";
    private static final String PASSWORD = "unaClaveSegura123";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private NotificationRepository notificationRepository;
    /** Se emite directamente en vez de esperar al job: más rápido y determinista. */
    @Autowired
    private NotificationService notificationService;

    private String token;
    private UUID userId;

    @BeforeEach
    void setUp() throws Exception {
        userRepository.deleteAll();
        token = registerAndGetToken("kevin@numi.app");
        userId = userRepository.findByEmailIgnoringCase("kevin@numi.app").orElseThrow().getId();
    }

    @Nested
    @DisplayName("Deduplicación")
    class Dedupe {

        @Test
        @DisplayName("la misma clave dos veces crea UNA sola notificación")
        void sameKeyOnlyOnce() throws Exception {
            String key = "budget:threshold:abc:2026-07";

            assertThat(emit(key)).as("la primera se crea").isTrue();
            assertThat(emit(key)).as("la segunda se descarta").isFalse();

            assertThat(notificationRepository.count()).isEqualTo(1);
        }

        @Test
        @DisplayName("el job puede correr TODOS los días sin repetir el aviso")
        void dailyJobDoesNotSpam() throws Exception {
            String key = "budget:threshold:abc:2026-07";

            for (int day = 0; day < 30; day++) {
                emit(key);
            }

            assertThat(notificationRepository.count()).isEqualTo(1);
        }

        @Test
        @DisplayName("claves distintas por período SÍ crean avisos distintos")
        void differentPeriodsCreateDifferentNotifications() throws Exception {
            emit("budget:threshold:abc:2026-07");
            emit("budget:threshold:abc:2026-08");

            assertThat(notificationRepository.count()).isEqualTo(2);
        }

        @Test
        @DisplayName("WARNING y EXCEEDED son claves distintas: el segundo aviso llega")
        void thresholdAndExceededAreSeparate() throws Exception {
            emit("budget:threshold:abc:2026-07");
            emit("budget:exceeded:abc:2026-07");

            assertThat(notificationRepository.count()).isEqualTo(2);
        }

        @Test
        @DisplayName("el índice único lo impide incluso saltándose el servicio")
        void uniqueIndexBlocksDuplicates() throws Exception {
            emit("budget:threshold:abc:2026-07");

            var user = userRepository.findById(userId).orElseThrow();

            org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                            notificationRepository.saveAndFlush(
                                    com.numi.modules.notification.entity.Notification.builder()
                                            .user(user)
                                            .type(NotificationType.BUDGET_THRESHOLD)
                                            .title("Duplicada")
                                            .message("No debería entrar")
                                            .dedupeKey("budget:threshold:abc:2026-07")
                                            .build()))
                    .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        }

        @Test
        @DisplayName("la misma clave en OTRO usuario sí se crea")
        void sameKeyDifferentUsers() throws Exception {
            emit("budget:threshold:abc:2026-07");

            String otherToken = registerAndGetToken("otra@numi.app");
            UUID otherId = userRepository.findByEmailIgnoringCase("otra@numi.app").orElseThrow().getId();

            // la unicidad es (user_id, dedupe_key)
            assertThat(notificationService.notify(otherId, NotificationType.BUDGET_THRESHOLD,
                    "budget:threshold:abc:2026-07", "Aviso", "Mensaje", null)).isTrue();

            assertThat(notificationRepository.count()).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("Preferencias")
    class Preferences {

        @Test
        @DisplayName("todos los tipos vienen activados por defecto")
        void allEnabledByDefault() throws Exception {
            mockMvc.perform(get(NOTIFICATIONS + "/preferences").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(NotificationType.values().length))
                    .andExpect(jsonPath("$[?(@.enabled == false)]").doesNotExist());
        }

        @Test
        @DisplayName("un tipo desactivado no genera notificaciones")
        void disabledTypeIsNotEmitted() throws Exception {
            mockMvc.perform(put(NOTIFICATIONS + "/preferences").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("preferences", Map.of("BUDGET_THRESHOLD", false)))))
                    .andExpect(status().isOk());

            assertThat(emit("budget:threshold:abc:2026-07")).isFalse();
            assertThat(notificationRepository.count()).isZero();
        }

        @Test
        @DisplayName("desactivar un tipo no afecta a los demás")
        void disablingOneTypeKeepsOthers() throws Exception {
            mockMvc.perform(put(NOTIFICATIONS + "/preferences").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("preferences", Map.of("BUDGET_THRESHOLD", false)))))
                    .andExpect(status().isOk());

            assertThat(notificationService.notify(userId, NotificationType.BUDGET_EXCEEDED,
                    "budget:exceeded:abc:2026-07", "Te pasaste", "Mensaje", null)).isTrue();
        }

        @Test
        @DisplayName("se puede reactivar")
        void canReEnable() throws Exception {
            updatePreference("BUDGET_THRESHOLD", false);
            assertThat(emit("k1")).isFalse();

            updatePreference("BUDGET_THRESHOLD", true);
            assertThat(emit("k2")).isTrue();
        }
    }

    @Nested
    @DisplayName("Lectura")
    class Reading {

        @Test
        @DisplayName("sin token -> 401")
        void requiresAuthentication() throws Exception {
            mockMvc.perform(get(NOTIFICATIONS)).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("cuenta las no leídas")
        void countsUnread() throws Exception {
            emit("k1");
            emit("k2");
            emit("k3");

            mockMvc.perform(get(NOTIFICATIONS + "/unread-count").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.unread").value(3));
        }

        @Test
        @DisplayName("marcar una como leída baja el contador")
        void markingReadDecrementsCount() throws Exception {
            emit("k1");
            emit("k2");

            String id = notificationRepository.findAll().get(0).getId().toString();

            mockMvc.perform(patch(NOTIFICATIONS + "/" + id + "/read").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.read").value(true))
                    .andExpect(jsonPath("$.readAt").isNotEmpty());

            mockMvc.perform(get(NOTIFICATIONS + "/unread-count").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.unread").value(1));
        }

        @Test
        @DisplayName("marcar todas deja el contador a cero")
        void markAllRead() throws Exception {
            emit("k1");
            emit("k2");
            emit("k3");

            mockMvc.perform(post(NOTIFICATIONS + "/read-all").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.unread").value(0));

            mockMvc.perform(get(NOTIFICATIONS + "/unread-count").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.unread").value(0));
        }

        @Test
        @DisplayName("filtra por leídas / sin leer")
        void filtersByReadState() throws Exception {
            emit("k1");
            emit("k2");
            String id = notificationRepository.findAll().get(0).getId().toString();
            mockMvc.perform(patch(NOTIFICATIONS + "/" + id + "/read").header("Authorization", "Bearer " + token));

            mockMvc.perform(get(NOTIFICATIONS + "?read=false").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.totalElements").value(1));
            mockMvc.perform(get(NOTIFICATIONS + "?read=true").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.totalElements").value(1));
            mockMvc.perform(get(NOTIFICATIONS).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.totalElements").value(2));
        }

        @Test
        @DisplayName("el payload sobrevive al viaje por jsonb")
        void payloadRoundTrips() throws Exception {
            notificationService.notify(userId, NotificationType.BUDGET_THRESHOLD, "k1",
                    "Aviso", "Mensaje",
                    Map.of("budgetId", "abc-123", "period", "2026-07"));

            mockMvc.perform(get(NOTIFICATIONS).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.content[0].payload.budgetId").value("abc-123"))
                    .andExpect(jsonPath("$.content[0].payload.period").value("2026-07"));
        }

        @Test
        @DisplayName("la notificación de otro usuario -> 404")
        void isolatesUsers() throws Exception {
            emit("k1");
            String id = notificationRepository.findAll().get(0).getId().toString();
            String otherToken = registerAndGetToken("otra@numi.app");

            mockMvc.perform(patch(NOTIFICATIONS + "/" + id + "/read")
                            .header("Authorization", "Bearer " + otherToken))
                    .andExpect(status().isNotFound());

            mockMvc.perform(get(NOTIFICATIONS).header("Authorization", "Bearer " + otherToken))
                    .andExpect(jsonPath("$.totalElements").value(0));
        }
    }

    private boolean emit(String dedupeKey) {
        return notificationService.notify(userId, NotificationType.BUDGET_THRESHOLD, dedupeKey,
                "Presupuesto cerca del límite", "Llevas el 85% en Restaurantes", null);
    }

    private void updatePreference(String type, boolean enabled) throws Exception {
        mockMvc.perform(put(NOTIFICATIONS + "/preferences").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("preferences", Map.of(type, enabled)))))
                .andExpect(status().isOk());
    }

    private String registerAndGetToken(String email) throws Exception {
        String body = mockMvc.perform(post(REGISTER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", PASSWORD, "fullName", "Persona"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("accessToken").asString();
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }
}
