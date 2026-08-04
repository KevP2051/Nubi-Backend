package com.numi.modules.sync;

import com.numi.TestcontainersConfiguration;
import com.numi.common.sync.TombstoneRepository;
import com.numi.common.sync.TombstoneService;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Lo que necesita un cliente con base de datos local: crear con su propio id sin
 * duplicar al reintentar, y enterarse de lo que cambió y de lo que desapareció.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class SyncControllerIT {

    private static final String SYNC = "/api/v1/sync/changes";
    private static final String TX = "/api/v1/transactions";
    private static final String CATEGORIES = "/api/v1/categories";
    private static final String PLANS = "/api/v1/monthly-plans";
    private static final String REGISTER = "/api/v1/auth/register";
    private static final String PASSWORD = "unaClaveSegura123";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private TombstoneRepository tombstoneRepository;
    /** Para envejecer una lápida sin esperar 90 días. */
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TransactionTemplate transactionTemplate;

    private String token;
    private String mercadoId;

    @BeforeEach
    void setUp() throws Exception {
        userRepository.deleteAll();
        token = registerAndGetToken("kevin@numi.app");
        mercadoId = findCategory(token, "Mercado");
    }

    // ============================================================
    //  Ids del cliente
    // ============================================================

    @Nested
    @DisplayName("POST /transactions con id del cliente")
    class ClientIds {

        @Test
        @DisplayName("el movimiento se crea con el id que mandó el cliente")
        void honoursClientId() throws Exception {
            UUID id = UUID.randomUUID();

            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(txWithId(id, "45000.00"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").value(id.toString()));
        }

        @Test
        @DisplayName("reenviarlo devuelve el existente en vez de duplicarlo")
        void isIdempotent() throws Exception {
            UUID id = UUID.randomUUID();

            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(txWithId(id, "45000.00"))))
                    .andExpect(status().isCreated());

            // El reintento de un push offline: mismo id, y aquí encima con otro
            // importe. Debe ganar lo que ya está guardado, no crearse un segundo.
            String body = mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(txWithId(id, "999.00"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").value(id.toString()))
                    .andReturn().getResponse().getContentAsString();

            assertThat(new BigDecimal(objectMapper.readTree(body).get("amount").asString()))
                    .as("gana lo que ya estaba guardado")
                    .isEqualByComparingTo("45000.00");
            assertThat(count(TX)).isEqualTo(1);
        }

        @Test
        @DisplayName("un id que ya es de otro usuario -> 409")
        void rejectsSomeoneElsesId() throws Exception {
            UUID id = UUID.randomUUID();

            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(txWithId(id, "45000.00"))))
                    .andExpect(status().isCreated());

            String otherToken = registerAndGetToken("ana@numi.app");
            String otherCategory = findCategory(otherToken, "Mercado");

            Map<String, Object> payload = new HashMap<>(txWithId(id, "1000.00"));
            payload.put("categoryId", otherCategory);

            mockMvc.perform(post(TX).header("Authorization", "Bearer " + otherToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(payload)))
                    .andExpect(status().isConflict());
        }

        @Test
        @DisplayName("sin id, lo sigue poniendo el servidor")
        void stillGeneratesWhenAbsent() throws Exception {
            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(tx("45000.00"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").isNotEmpty());
        }
    }

    // ============================================================
    //  Delta
    // ============================================================

    @Nested
    @DisplayName("GET /sync/changes")
    class Changes {

        @Test
        @DisplayName("sin token -> 401")
        void requiresAuthentication() throws Exception {
            mockMvc.perform(get(SYNC)).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("sin 'since' baja todo, categorías sembradas incluidas")
        void fullSyncWithoutWatermark() throws Exception {
            create("45000.00");

            String body = sync(null);
            assertThat(node(body, "changes").get("transactions")).hasSize(1);
            assertThat(node(body, "changes").get("categories")).isNotEmpty();
            assertThat(node(body, "hasMore").asBoolean()).isFalse();
            assertThat(node(body, "fullResyncRequired").asBoolean()).isFalse();
        }

        @Test
        @DisplayName("con 'since' solo trae lo posterior")
        void deltaSkipsWhatTheClientAlreadyHas() throws Exception {
            create("45000.00");
            Instant watermark = Instant.now();

            // Un respiro: la marca de agua compara con updated_at, y sin él el
            // movimiento nuevo podría caer en el mismo instante.
            Thread.sleep(50);
            create("12000.00");

            String body = sync(watermark);
            JsonNode txs = node(body, "changes").get("transactions");
            assertThat(txs).hasSize(1);
            // Por valor y no por cadena: el importe viaja como número JSON, así
            // que "12000.0000" y "12000.0" son el mismo dinero.
            assertThat(new BigDecimal(txs.get(0).get("amount").asString()))
                    .isEqualByComparingTo("12000.00");
        }

        @Test
        @DisplayName("un movimiento borrado llega como lápida")
        void reportsDeletions() throws Exception {
            String id = create("45000.00");
            Instant watermark = Instant.now();
            Thread.sleep(50);

            mockMvc.perform(delete(TX + "/" + id).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            String body = sync(watermark);
            JsonNode deletions = node(body, "deletions");
            assertThat(deletions).hasSize(1);
            assertThat(deletions.get(0).get("entityType").asString()).isEqualTo("TRANSACTION");
            assertThat(deletions.get(0).get("id").asString()).isEqualTo(id);

            // Y ya no viene entre las altas: no existe.
            assertThat(node(body, "changes").get("transactions")).isEmpty();
        }

        @Test
        @DisplayName("archivar una categoría viaja como cambio, no como lápida")
        void archivingIsAnUpdate() throws Exception {
            Instant watermark = Instant.now();
            Thread.sleep(50);

            mockMvc.perform(delete(CATEGORIES + "/" + mercadoId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            String body = sync(watermark);
            assertThat(node(body, "deletions")).isEmpty();

            JsonNode categories = node(body, "changes").get("categories");
            assertThat(categories).hasSize(1);
            assertThat(categories.get(0).get("archivedAt").isNull()).isFalse();
        }

        @Test
        @DisplayName("una marca de agua más vieja que la retención pide resincronizar entero")
        void demandsFullResyncBeyondRetention() throws Exception {
            create("45000.00");

            Instant tooOld = Instant.now()
                    .minus(TombstoneService.RETENTION_DAYS + 1, ChronoUnit.DAYS);

            String body = sync(tooOld);
            assertThat(node(body, "fullResyncRequired").asBoolean()).isTrue();
            assertThat(node(body, "changes").get("transactions")).isEmpty();
            // Ausente, no null: la configuración de Jackson omite los nulos. El
            // cliente lo lee igual, porque su campo es opcional.
            assertThat(objectMapper.readTree(body).has("nextSince")).isFalse();
        }

        @Test
        @DisplayName("el bucle del cliente termina y entrega todo aunque paginen varias entidades a la vez")
        void paginates() throws Exception {
            create("1000.00");
            create("2000.00");
            create("3000.00");

            // Con un límite tan bajo también se trunca el flujo de categorías
            // (el registro siembra unas cuantas), y su marca de agua es anterior
            // a la de los movimientos. La respuesta manda la MENOR de las dos, así
            // que algunos movimientos vuelven a bajar en la vuelta siguiente. Es
            // deliberado: reenviar de más es inofensivo —el cliente hace upsert—
            // y avanzar a la mayor se saltaría categorías para siempre.
            Set<String> seen = new HashSet<>();
            String since = null;
            boolean hasMore = true;
            int pages = 0;

            while (hasMore) {
                var request = get(SYNC).header("Authorization", "Bearer " + token)
                        .param("limit", "2");
                if (since != null) {
                    request = request.param("since", since);
                }
                String body = mockMvc.perform(request)
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString();

                for (JsonNode tx : node(body, "changes").get("transactions")) {
                    seen.add(tx.get("id").asString());
                }
                hasMore = node(body, "hasMore").asBoolean();
                since = node(body, "nextSince").asString();

                assertThat(++pages)
                        .as("la paginación tiene que avanzar, no dar vueltas")
                        .isLessThan(50);
            }

            assertThat(seen).hasSize(3);
        }

        @Test
        @DisplayName("el plan viaja entero, con sus líneas dentro")
        void shipsPlansWithTheirItems() throws Exception {
            mockMvc.perform(post(PLANS).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of(
                                    "year", 2026, "month", 7,
                                    "items", List.of(Map.of(
                                            "categoryId", mercadoId,
                                            "expectedAmount", new BigDecimal("500000.00")))))))
                    .andExpect(status().isCreated());

            JsonNode plans = node(sync(null), "changes").get("monthlyPlans");
            assertThat(plans).hasSize(1);
            assertThat(plans.get(0).get("items")).hasSize(1);
        }

        @Test
        @DisplayName("una línea nueva arrastra a su plan aunque el plan no se toque")
        void aNewItemDragsItsParent() throws Exception {
            String body = mockMvc.perform(post(PLANS).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("year", 2026, "month", 8))))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            String planId = objectMapper.readTree(body).get("id").asString();

            Instant watermark = Instant.now();
            Thread.sleep(50);

            mockMvc.perform(post(PLANS + "/" + planId + "/items")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of(
                                    "categoryId", mercadoId,
                                    "expectedAmount", new BigDecimal("120000.00")))))
                    .andExpect(status().isCreated());

            // Sin la condición EXISTS sobre las líneas, este delta vendría vacío
            // y el cliente no vería nunca la línea nueva.
            JsonNode plans = node(sync(watermark), "changes").get("monthlyPlans");
            assertThat(plans).hasSize(1);
            assertThat(plans.get(0).get("items")).hasSize(1);
        }

        @Test
        @DisplayName("las preferencias solo viajan si cambiaron")
        void shipsPreferencesOnlyWhenTouched() throws Exception {
            assertThat(node(sync(null), "changes").get("preferences").isNull())
                    .as("en la primera sincronización sí, porque se crearon al registrarse")
                    .isFalse();

            Instant watermark = Instant.now();
            Thread.sleep(50);

            JsonNode changes = node(sync(watermark), "changes");
            assertThat(changes.has("preferences") && !changes.get("preferences").isNull())
                    .as("sin tocarlas, no")
                    .isFalse();
        }

        @Test
        @DisplayName("cada usuario solo ve lo suyo")
        void isolatesUsers() throws Exception {
            create("45000.00");

            String otherToken = registerAndGetToken("ana@numi.app");
            String body = mockMvc.perform(get(SYNC).header("Authorization", "Bearer " + otherToken))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            assertThat(node(body, "changes").get("transactions")).isEmpty();
        }
    }

    // ============================================================
    //  Lápidas
    // ============================================================

    @Nested
    @DisplayName("sync_tombstones")
    class Tombstones {

        @Test
        @DisplayName("borrar dos veces refresca la lápida en vez de duplicarla")
        void deleteIsIdempotent() throws Exception {
            UUID id = UUID.randomUUID();

            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(txWithId(id, "45000.00"))))
                    .andExpect(status().isCreated());
            mockMvc.perform(delete(TX + "/" + id).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            // El cliente reproduce su cola: vuelve a crear el mismo id y lo
            // vuelve a borrar. La constraint de unicidad no puede reventar.
            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(txWithId(id, "45000.00"))))
                    .andExpect(status().isCreated());
            mockMvc.perform(delete(TX + "/" + id).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            assertThat(tombstoneRepository.count()).isEqualTo(1);
        }

        @Test
        @DisplayName("la purga se lleva las que caen fuera de la retención")
        void purgesOldOnes() throws Exception {
            String id = create("45000.00");
            mockMvc.perform(delete(TX + "/" + id).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            jdbcTemplate.update("UPDATE sync_tombstones SET deleted_at = now() - interval '120 days'");

            // Dentro de una transacción: un @Modifying sin ella lanza
            // TransactionRequiredException. En producción la abre el propio job.
            int removed = transactionTemplate.execute(status -> tombstoneRepository.deleteOlderThan(
                    Instant.now().minus(TombstoneService.RETENTION_DAYS, ChronoUnit.DAYS)));

            assertThat(removed).isEqualTo(1);
            assertThat(tombstoneRepository.count()).isZero();
        }
    }

    // ============================================================
    //  Helpers
    // ============================================================

    private String sync(Instant since) throws Exception {
        var request = get(SYNC).header("Authorization", "Bearer " + token);
        if (since != null) {
            request = request.param("since", since.toString());
        }
        return mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private JsonNode node(String body, String field) {
        return objectMapper.readTree(body).get(field);
    }

    private String create(String amount) throws Exception {
        String body = mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(tx(amount))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asString();
    }

    private int count(String path) throws Exception {
        String body = mockMvc.perform(get(path).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("totalElements").asInt();
    }

    private Map<String, Object> tx(String amount) {
        return Map.of(
                "categoryId", mercadoId,
                "amount", new BigDecimal(amount),
                "transactionDate", LocalDate.now().toString(),
                "description", "Mercado");
    }

    private Map<String, Object> txWithId(UUID id, String amount) {
        Map<String, Object> payload = new HashMap<>(tx(amount));
        payload.put("id", id.toString());
        return payload;
    }

    private String registerAndGetToken(String email) throws Exception {
        String body = mockMvc.perform(post(REGISTER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", PASSWORD, "fullName", "Persona"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("accessToken").asString();
    }

    private String findCategory(String userToken, String name) throws Exception {
        String body = mockMvc.perform(get(CATEGORIES).header("Authorization", "Bearer " + userToken))
                .andReturn().getResponse().getContentAsString();
        for (JsonNode node : objectMapper.readTree(body)) {
            if (name.equals(node.get("name").asString())) {
                return node.get("id").asString();
            }
        }
        throw new AssertionError("No se encontró la categoría '" + name + "'");
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }
}
