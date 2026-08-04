package com.numi.modules.recurring;

import com.numi.TestcontainersConfiguration;
import com.numi.modules.recurring.entity.RecurringTransaction;
import com.numi.modules.recurring.repository.RecurringOccurrenceRepository;
import com.numi.modules.recurring.repository.RecurringTransactionRepository;
import com.numi.modules.recurring.service.RecurringService;
import com.numi.modules.transaction.repository.TransactionRepository;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class RecurringControllerIT {

    private static final String RECURRING = "/api/v1/recurring-transactions";
    private static final String TX = "/api/v1/transactions";
    private static final String CATEGORIES = "/api/v1/categories";
    private static final String REGISTER = "/api/v1/auth/register";
    private static final String PASSWORD = "unaClaveSegura123";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private RecurringTransactionRepository recurringRepository;
    @Autowired
    private RecurringOccurrenceRepository occurrenceRepository;
    @Autowired
    private TransactionRepository transactionRepository;
    /** Se invoca directamente en vez de esperar al cron: más rápido y determinista. */
    @Autowired
    private RecurringService recurringService;

    private String token;
    private String mercadoId;

    @BeforeEach
    void setUp() throws Exception {
        userRepository.deleteAll();
        token = registerAndGetToken("kevin@numi.app");
        mercadoId = findCategory(token, "Mercado");
    }

    // ============================================================
    //  Idempotencia — lo más importante del módulo
    // ============================================================

    @Nested
    @DisplayName("Idempotencia del generador")
    class Idempotency {

        @Test
        @DisplayName("correr la generación DOS VECES no duplica movimientos")
        void runningTwiceDoesNotDuplicate() throws Exception {
            String id = createRule(LocalDate.of(2026, 1, 5), "MONTHLY", true, null, null);
            LocalDate today = LocalDate.of(2026, 3, 10);

            int first = recurringService.generateDue(UUID.fromString(id), today);
            assertThat(first).as("primera pasada: enero, febrero y marzo").isEqualTo(3);

            // Segunda pasada el mismo día: un reintento, un reinicio, otra
            // instancia. La restricción única es lo que impide cobrar dos veces.
            int second = recurringService.generateDue(UUID.fromString(id), today);

            assertThat(second).as("segunda pasada: nada nuevo").isZero();
            assertThat(occurrenceRepository.count()).isEqualTo(3);
            assertThat(transactionRepository.count()).isEqualTo(3);
        }

        @Test
        @DisplayName("la restricción única impide la ocurrencia duplicada incluso saltándose el servicio")
        void uniqueConstraintBlocksDuplicates() throws Exception {
            String id = createRule(LocalDate.of(2026, 3, 5), "MONTHLY", true, null, null);
            recurringService.generateDue(UUID.fromString(id), LocalDate.of(2026, 3, 10));

            long before = occurrenceRepository.count();
            RecurringTransaction rule = recurringRepository.findById(UUID.fromString(id)).orElseThrow();

            // Se intenta insertar la misma (regla, fecha) por debajo del servicio.
            org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                            occurrenceRepository.saveAndFlush(
                                    com.numi.modules.recurring.entity.RecurringOccurrence.builder()
                                            .recurringTransaction(rule)
                                            .scheduledDate(LocalDate.of(2026, 3, 5))
                                            .build()))
                    .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);

            assertThat(occurrenceRepository.count()).isEqualTo(before);
        }
    }

    // ============================================================
    //  Recorte de día end-to-end
    // ============================================================

    @Test
    @DisplayName("una regla del día 31 genera en TODOS los meses, recortando cuando hace falta")
    void clampsDayAcrossMonths() throws Exception {
        String id = createRule(LocalDate.of(2026, 1, 31), "MONTHLY", true, null, null);
        recurringService.generateDue(UUID.fromString(id), LocalDate.of(2026, 4, 30));

        assertThat(occurrenceRepository.findAll())
                .extracting(o -> o.getScheduledDate().toString())
                .containsExactlyInAnyOrder(
                        "2026-01-31",
                        "2026-02-28",   // febrero: recortado
                        "2026-03-31",   // marzo: día original RECUPERADO
                        "2026-04-30");  // abril: recortado
    }

    // ============================================================
    //  autoPost
    // ============================================================

    @Nested
    @DisplayName("autoPost")
    class AutoPost {

        @Test
        @DisplayName("con autoPost=false deja la ocurrencia PENDING y no toca el balance")
        void pendingByDefault() throws Exception {
            String id = createRule(LocalDate.of(2026, 3, 5), "MONTHLY", false, null, null);
            recurringService.generateDue(UUID.fromString(id), LocalDate.of(2026, 3, 10));

            assertThat(occurrenceRepository.findAll())
                    .singleElement()
                    .satisfies(o -> {
                        assertThat(o.getStatus().name()).isEqualTo("PENDING");
                        assertThat(o.getTransaction()).isNull();
                    });

            // El balance no se ha tocado: el usuario aún no lo ha autorizado.
            assertThat(transactionRepository.count()).isZero();
        }

        @Test
        @DisplayName("con autoPost=true crea la transacción confirmada")
        void autoPostCreatesTransaction() throws Exception {
            String id = createRule(LocalDate.of(2026, 3, 5), "MONTHLY", true, null, null);
            recurringService.generateDue(UUID.fromString(id), LocalDate.of(2026, 3, 10));

            assertThat(occurrenceRepository.findAll())
                    .singleElement()
                    .satisfies(o -> {
                        assertThat(o.getStatus().name()).isEqualTo("CONFIRMED");
                        assertThat(o.getTransaction()).isNotNull();
                    });

            assertThat(transactionRepository.findAll())
                    .singleElement()
                    .satisfies(t -> {
                        assertThat(t.getSource().name()).isEqualTo("RECURRING");
                        // Deja rastro de qué regla lo generó.
                        assertThat(t.getSourceReferenceId()).isEqualTo(UUID.fromString(id));
                    });
        }

        @Test
        @DisplayName("confirmar una ocurrencia PENDING crea el movimiento")
        void confirmingCreatesTransaction() throws Exception {
            String id = createRule(LocalDate.of(2026, 3, 5), "MONTHLY", false, null, null);
            recurringService.generateDue(UUID.fromString(id), LocalDate.of(2026, 3, 10));

            String occurrenceId = occurrenceRepository.findAll().get(0).getId().toString();

            mockMvc.perform(post(RECURRING + "/occurrences/" + occurrenceId + "/confirm")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CONFIRMED"))
                    .andExpect(jsonPath("$.transactionId").isNotEmpty());

            assertThat(transactionRepository.count()).isEqualTo(1);
        }

        @Test
        @DisplayName("confirmar dos veces -> 422")
        void cannotConfirmTwice() throws Exception {
            String id = createRule(LocalDate.of(2026, 3, 5), "MONTHLY", false, null, null);
            recurringService.generateDue(UUID.fromString(id), LocalDate.of(2026, 3, 10));
            String occurrenceId = occurrenceRepository.findAll().get(0).getId().toString();

            mockMvc.perform(post(RECURRING + "/occurrences/" + occurrenceId + "/confirm")
                    .header("Authorization", "Bearer " + token)).andExpect(status().isOk());

            mockMvc.perform(post(RECURRING + "/occurrences/" + occurrenceId + "/confirm")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnprocessableContent());

            assertThat(transactionRepository.count()).isEqualTo(1);
        }

        @Test
        @DisplayName("descartar una ocurrencia impide que se regenere")
        void skippedOccurrenceIsNotRegenerated() throws Exception {
            String id = createRule(LocalDate.of(2026, 3, 5), "MONTHLY", false, null, null);
            recurringService.generateDue(UUID.fromString(id), LocalDate.of(2026, 3, 10));
            String occurrenceId = occurrenceRepository.findAll().get(0).getId().toString();

            mockMvc.perform(post(RECURRING + "/occurrences/" + occurrenceId + "/skip")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("SKIPPED"));

            // La fila SKIPPED sigue ocupando su fecha: si se borrara, el
            // scheduler regeneraría mañana lo que el usuario acaba de descartar.
            recurringService.generateDue(UUID.fromString(id), LocalDate.of(2026, 3, 10));

            assertThat(occurrenceRepository.count()).isEqualTo(1);
            assertThat(transactionRepository.count()).isZero();
        }
    }

    // ============================================================
    //  Fin de regla
    // ============================================================

    @Nested
    @DisplayName("Fin de regla")
    class RuleEnd {

        @Test
        @DisplayName("maxOccurrences: genera exactamente ese número y se desactiva")
        void stopsAtMaxOccurrences() throws Exception {
            String id = createRule(LocalDate.of(2026, 1, 5), "MONTHLY", true, null, 3);
            recurringService.generateDue(UUID.fromString(id), LocalDate.of(2026, 12, 31));

            assertThat(occurrenceRepository.count()).isEqualTo(3);

            RecurringTransaction reloaded = recurringRepository.findById(UUID.fromString(id)).orElseThrow();
            assertThat(reloaded.isActive()).isFalse();
            assertThat(reloaded.getNextOccurrenceDate()).isNull();
        }

        @Test
        @DisplayName("endDate: no genera más allá")
        void stopsAtEndDate() throws Exception {
            String id = createRule(LocalDate.of(2026, 1, 5), "MONTHLY", true,
                    LocalDate.of(2026, 2, 28), null);
            recurringService.generateDue(UUID.fromString(id), LocalDate.of(2026, 12, 31));

            assertThat(occurrenceRepository.findAll())
                    .extracting(o -> o.getScheduledDate().toString())
                    .containsExactlyInAnyOrder("2026-01-05", "2026-02-05");
        }

        @Test
        @DisplayName("una regla vieja no genera más de 24 de golpe")
        void capsOccurrencesPerRun() throws Exception {
            // Regla semanal de hace tres años: 150+ ocurrencias pendientes.
            String id = createRule(LocalDate.of(2023, 1, 5), "WEEKLY", true, null, null);
            RecurringTransaction rule = recurringRepository.findById(UUID.fromString(id)).orElseThrow();

            int generated = recurringService.generateDue(UUID.fromString(id), LocalDate.of(2026, 3, 10));

            // Sin el tope, el balance del usuario se desplomaría de golpe sin
            // que nadie pudiera reaccionar.
            assertThat(generated).isEqualTo(24);
            assertThat(recurringRepository.findById(UUID.fromString(id)).orElseThrow().isActive()).isTrue();
        }
    }

    // ============================================================
    //  CRUD y reglas
    // ============================================================

    @Nested
    @DisplayName("CRUD")
    class Crud {

        @Test
        @DisplayName("sin token -> 401")
        void requiresAuthentication() throws Exception {
            mockMvc.perform(get(RECURRING)).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("el tipo se deriva de la categoría y autoPost por defecto es false")
        void derivesTypeAndDefaultsAutoPost() throws Exception {
            mockMvc.perform(post(RECURRING).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(rule(mercadoId, "45000.00", LocalDate.of(2026, 3, 5), "MONTHLY", null, null, null))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.type").value("EXPENSE"))
                    .andExpect(jsonPath("$.autoPost").value(false))
                    .andExpect(jsonPath("$.intervalCount").value(1))
                    .andExpect(jsonPath("$.nextOccurrenceDate").value("2026-03-05"));
        }

        @Test
        @DisplayName("endDate anterior a startDate -> 422")
        void rejectsEndBeforeStart() throws Exception {
            mockMvc.perform(post(RECURRING).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(rule(mercadoId, "45000.00", LocalDate.of(2026, 3, 5),
                                    "MONTHLY", LocalDate.of(2026, 1, 1), null, null))))
                    .andExpect(status().isUnprocessableContent());
        }

        @Test
        @DisplayName("borrar la regla NO borra las transacciones ya generadas")
        void deletingRuleKeepsTransactions() throws Exception {
            String id = createRule(LocalDate.of(2026, 3, 5), "MONTHLY", true, null, null);
            recurringService.generateDue(UUID.fromString(id), LocalDate.of(2026, 3, 10));

            assertThat(transactionRepository.count()).isEqualTo(1);

            mockMvc.perform(delete(RECURRING + "/" + id).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            // Fueron gastos reales: borras la regla para dejar de pagar Netflix,
            // no para fingir que nunca lo pagaste.
            assertThat(transactionRepository.count()).isEqualTo(1);
            assertThat(occurrenceRepository.count()).isZero();
        }

        @Test
        @DisplayName("pausar detiene la generación")
        void pausingStopsGeneration() throws Exception {
            String id = createRule(LocalDate.of(2026, 3, 5), "MONTHLY", true, null, null);

            mockMvc.perform(patch(RECURRING + "/" + id + "/status")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("active", false))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.active").value(false));

            RecurringTransaction rule = recurringRepository.findById(UUID.fromString(id)).orElseThrow();
            assertThat(recurringService.generateDue(UUID.fromString(id), LocalDate.of(2026, 6, 30))).isZero();
        }

        @Test
        @DisplayName("la regla de otro usuario -> 404")
        void isolatesUsers() throws Exception {
            String id = createRule(LocalDate.of(2026, 3, 5), "MONTHLY", true, null, null);
            String otherToken = registerAndGetToken("otra@numi.app");

            mockMvc.perform(get(RECURRING + "/" + id).header("Authorization", "Bearer " + otherToken))
                    .andExpect(status().isNotFound());
            mockMvc.perform(get(RECURRING).header("Authorization", "Bearer " + otherToken))
                    .andExpect(jsonPath("$.length()").value(0));
        }
    }

    // ============================================================
    //  Utilidades
    // ============================================================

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
        for (JsonNode n : objectMapper.readTree(body)) {
            if (name.equals(n.get("name").asString()) && "EXPENSE".equals(n.get("type").asString())) {
                return n.get("id").asString();
            }
        }
        throw new AssertionError("No se encontró la categoría " + name);
    }

    private String createRule(LocalDate start, String frequency, boolean autoPost,
                              LocalDate endDate, Integer maxOccurrences) throws Exception {
        String body = mockMvc.perform(post(RECURRING).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(rule(mercadoId, "45000.00", start, frequency, endDate, maxOccurrences, autoPost))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asString();
    }

    private Map<String, Object> rule(String categoryId, String amount, LocalDate start, String frequency,
                                     LocalDate endDate, Integer maxOccurrences, Boolean autoPost) {
        Map<String, Object> map = new HashMap<>();
        map.put("categoryId", categoryId);
        map.put("amount", new BigDecimal(amount));
        map.put("description", "Netflix");
        map.put("frequency", frequency);
        map.put("startDate", start.toString());
        if (endDate != null) {
            map.put("endDate", endDate.toString());
        }
        if (maxOccurrences != null) {
            map.put("maxOccurrences", maxOccurrences);
        }
        if (autoPost != null) {
            map.put("autoPost", autoPost);
        }
        return map;
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }
}
