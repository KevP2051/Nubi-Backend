package com.numi.modules.savings;

import com.numi.TestcontainersConfiguration;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class SavingsControllerIT {

    private static final String GOALS = "/api/v1/savings-goals";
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
    private TransactionRepository transactionRepository;

    private String token;

    @BeforeEach
    void setUp() throws Exception {
        userRepository.deleteAll();
        token = registerAndGetToken("kevin@numi.app");
    }

    // ============================================================
    //  El ciclo del dinero — decisión #3
    // ============================================================

    @Nested
    @DisplayName("El ciclo apartar / retirar")
    class MoneyCycle {

        @Test
        @DisplayName("aportar con createTransaction=true genera un GASTO: el dinero deja de estar disponible")
        void depositCreatesExpense() throws Exception {
            String goalId = createGoal("Viaje a Japón", "12000000.00", null);

            mockMvc.perform(post(GOALS + "/" + goalId + "/contributions")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(contribution("DEPOSIT", "500000.00", true))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.transactionId").isNotEmpty());

            // Se compara por ID y no con getCategory().getSystemKey(): la relación
            // es LAZY y aquí no hay sesión abierta. getId() sí lo resuelve el
            // proxy sin ir a la BD.
            String savingsCategoryId = findCategoryBySystemKey("SAVINGS");

            assertThat(transactionRepository.findAll())
                    .singleElement()
                    .satisfies(t -> {
                        assertThat(t.getType().name()).isEqualTo("EXPENSE");
                        assertThat(t.getCategory().getId().toString()).isEqualTo(savingsCategoryId);
                        assertThat(t.getDescription()).contains("Viaje a Japón");
                    });
        }

        @Test
        @DisplayName("retirar genera un INGRESO: el dinero vuelve a estar disponible")
        void withdrawalCreatesIncome() throws Exception {
            String goalId = createGoal("Viaje a Japón", "12000000.00", null);
            contribute(goalId, "DEPOSIT", "500000.00", true);

            mockMvc.perform(post(GOALS + "/" + goalId + "/contributions")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(contribution("WITHDRAWAL", "500000.00", true))))
                    .andExpect(status().isCreated());

            // Sin esta categoría de ingreso, retirar para gastar descontaría dos
            // veces: una al apartar y otra al comprar.
            String withdrawalCategoryId = findCategoryBySystemKey("SAVINGS_WITHDRAWAL");

            assertThat(transactionRepository.findAll())
                    .filteredOn(t -> t.getType().name().equals("INCOME"))
                    .singleElement()
                    .satisfies(t -> assertThat(t.getCategory().getId().toString()).isEqualTo(withdrawalCategoryId));
        }

        @Test
        @DisplayName("el ciclo completo cuadra: apartar, retirar y gastar suman -500k, no -1M")
        void fullCycleBalancesOut() throws Exception {
            String goalId = createGoal("Viaje a Japón", "12000000.00", null);

            // 1. Aparto 500k -> el balance baja.
            contribute(goalId, "DEPOSIT", "500000.00", true);
            // 2. Retiro 500k para usarlo -> vuelve al balance.
            contribute(goalId, "WITHDRAWAL", "500000.00", true);
            // 3. Compro el vuelo -> el balance baja de verdad.
            String viajes = findCategory("Entretenimiento", "EXPENSE");
            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("categoryId", viajes, "amount", new BigDecimal("500000.00"),
                                    "transactionDate", LocalDate.of(2026, 3, 15).toString(),
                                    "description", "Vuelo a Tokio"))))
                    .andExpect(status().isCreated());

            String summary = mockMvc.perform(get(TX + "/summary").header("Authorization", "Bearer " + token))
                    .andReturn().getResponse().getContentAsString();

            // -500k (aporte) +500k (retiro) -500k (vuelo) = -500k.
            assertAmount(summary, "$.net", "-500000");
        }

        @Test
        @DisplayName("createTransaction=false solo apunta el apartado: el balance no cambia")
        void contributionWithoutTransaction() throws Exception {
            String goalId = createGoal("Fondo de emergencia", "5000000.00", null);

            // Sirve para cargar ahorro que YA tenías antes de usar Numi, sin
            // inventar movimientos que nunca ocurrieron.
            mockMvc.perform(post(GOALS + "/" + goalId + "/contributions")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(contribution("DEPOSIT", "2000000.00", false))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.transactionId").doesNotExist());

            assertThat(transactionRepository.count()).isZero();

            // Pero la meta sí lo cuenta.
            assertAmount(goal(goalId), "$.currentAmount", "2000000");
        }

        @Test
        @DisplayName("borrar un aporte con movimiento devuelve el dinero al balance")
        void deletingContributionRemovesTransaction() throws Exception {
            String goalId = createGoal("Viaje", "1000000.00", null);
            String contributionId = contribute(goalId, "DEPOSIT", "500000.00", true);

            assertThat(transactionRepository.count()).isEqualTo(1);

            mockMvc.perform(delete(GOALS + "/" + goalId + "/contributions/" + contributionId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            // El movimiento existía solo para representar ese apartado: dejarlo
            // huérfano sería un gasto en "Ahorro" que ya no ahorra nada.
            assertThat(transactionRepository.count()).isZero();
            assertAmount(goal(goalId), "$.currentAmount", "0");
        }

        @Test
        @DisplayName("borrar el GASTO se lleva la contribución: ese dinero nunca salió")
        void deletingTransactionCascadesToContribution() throws Exception {
            String goalId = createGoal("Viaje", "1000000.00", null);
            contribute(goalId, "DEPOSIT", "500000.00", true);

            String txId = transactionRepository.findAll().get(0).getId().toString();
            mockMvc.perform(delete(TX + "/" + txId).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            // ON DELETE CASCADE: si el gasto no ocurrió, la meta no puede seguir
            // contándolo como ahorrado.
            assertAmount(goal(goalId), "$.currentAmount", "0");
        }
    }

    // ============================================================
    //  Progreso
    // ============================================================

    @Nested
    @DisplayName("Progreso")
    class Progress {

        @Test
        @DisplayName("se calcula desde las contribuciones, no se almacena")
        void progressIsComputed() throws Exception {
            String goalId = createGoal("Viaje", "1000000.00", null);
            contribute(goalId, "DEPOSIT", "250000.00", false);
            contribute(goalId, "DEPOSIT", "150000.00", false);

            String body = goal(goalId);
            assertAmount(body, "$.currentAmount", "400000");
            assertAmount(body, "$.remainingAmount", "600000");
            assertAmount(body, "$.progressPercent", "40.00");
        }

        @Test
        @DisplayName("los retiros restan")
        void withdrawalsSubtract() throws Exception {
            String goalId = createGoal("Viaje", "1000000.00", null);
            contribute(goalId, "DEPOSIT", "500000.00", false);
            contribute(goalId, "WITHDRAWAL", "200000.00", false);

            assertAmount(goal(goalId), "$.currentAmount", "300000");
        }

        @Test
        @DisplayName("no se puede retirar más de lo acumulado")
        void cannotWithdrawMoreThanSaved() throws Exception {
            String goalId = createGoal("Viaje", "1000000.00", null);
            contribute(goalId, "DEPOSIT", "100000.00", false);

            mockMvc.perform(post(GOALS + "/" + goalId + "/contributions")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(contribution("WITHDRAWAL", "200000.00", false))))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("BUSINESS_RULE_VIOLATION"));
        }

        @Test
        @DisplayName("al alcanzar el objetivo la meta se completa sola")
        void completesOnReachingTarget() throws Exception {
            String goalId = createGoal("Viaje", "1000000.00", null);
            contribute(goalId, "DEPOSIT", "1000000.00", false);

            mockMvc.perform(get(GOALS + "/" + goalId).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.status").value("COMPLETED"))
                    .andExpect(jsonPath("$.completedAt").isNotEmpty());
        }

        @Test
        @DisplayName("superar el objetivo se permite: el porcentaje pasa de 100")
        void allowsExceedingTarget() throws Exception {
            String goalId = createGoal("Viaje", "1000000.00", null);
            contribute(goalId, "DEPOSIT", "1500000.00", false);

            String body = goal(goalId);
            assertAmount(body, "$.progressPercent", "150.00");
            // remainingAmount nunca es negativo: "te faltan -500k" no significa nada.
            assertAmount(body, "$.remainingAmount", "0");
        }

        @Test
        @DisplayName("retirar por debajo del objetivo reabre la meta")
        void reopensWhenFallingBelowTarget() throws Exception {
            String goalId = createGoal("Viaje", "1000000.00", null);
            contribute(goalId, "DEPOSIT", "1000000.00", false);
            mockMvc.perform(get(GOALS + "/" + goalId).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.status").value("COMPLETED"));

            contribute(goalId, "WITHDRAWAL", "300000.00", false);

            // Una meta "completada" con menos de lo necesario mentiría.
            mockMvc.perform(get(GOALS + "/" + goalId).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.completedAt").doesNotExist());
        }

        @Test
        @DisplayName("COMPLETED no se puede fijar a mano")
        void cannotForceCompleted() throws Exception {
            String goalId = createGoal("Viaje", "1000000.00", null);

            Map<String, Object> body = new HashMap<>();
            body.put("name", "Viaje");
            body.put("targetAmount", new BigDecimal("1000000.00"));
            body.put("status", "COMPLETED");

            // Permitirlo dejaría una meta "lograda" con cero ahorrado, y el
            // progreso dejaría de significar nada.
            mockMvc.perform(put(GOALS + "/" + goalId).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(body)))
                    .andExpect(status().isUnprocessableContent());
        }
    }

    // ============================================================
    //  Aislamiento
    // ============================================================

    @Test
    @DisplayName("la meta de otro usuario -> 404")
    void isolatesUsers() throws Exception {
        String goalId = createGoal("Viaje", "1000000.00", null);
        String otherToken = registerAndGetToken("otra@numi.app");

        mockMvc.perform(get(GOALS + "/" + goalId).header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(GOALS).header("Authorization", "Bearer " + otherToken))
                .andExpect(jsonPath("$.length()").value(0));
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

    /** Localiza una categoría de sistema por su systemKey, vía API. */
    private String findCategoryBySystemKey(String systemKey) throws Exception {
        String body = mockMvc.perform(get(CATEGORIES).header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString();
        for (JsonNode n : objectMapper.readTree(body)) {
            JsonNode key = n.get("systemKey");
            if (key != null && !key.isNull() && systemKey.equals(key.asString())) {
                return n.get("id").asString();
            }
        }
        throw new AssertionError("No se encontró la categoría con systemKey " + systemKey);
    }

    private String findCategory(String name, String type) throws Exception {
        String body = mockMvc.perform(get(CATEGORIES).header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString();
        for (JsonNode n : objectMapper.readTree(body)) {
            if (name.equals(n.get("name").asString()) && type.equals(n.get("type").asString())) {
                return n.get("id").asString();
            }
        }
        throw new AssertionError("No se encontró la categoría " + name);
    }

    private String createGoal(String name, String target, LocalDate targetDate) throws Exception {
        Map<String, Object> map = new HashMap<>();
        map.put("name", name);
        map.put("targetAmount", new BigDecimal(target));
        if (targetDate != null) {
            map.put("targetDate", targetDate.toString());
        }

        String body = mockMvc.perform(post(GOALS).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asString();
    }

    private String contribute(String goalId, String type, String amount, boolean createTransaction)
            throws Exception {
        String body = mockMvc.perform(post(GOALS + "/" + goalId + "/contributions")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(contribution(type, amount, createTransaction))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asString();
    }

    private Map<String, Object> contribution(String type, String amount, boolean createTransaction) {
        return Map.of(
                "type", type,
                "amount", new BigDecimal(amount),
                "contributionDate", LocalDate.of(2026, 3, 1).toString(),
                "createTransaction", createTransaction);
    }

    private String goal(String goalId) throws Exception {
        return mockMvc.perform(get(GOALS + "/" + goalId).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    /** Compara importes por VALOR: equals() de BigDecimal mira la escala. */
    private void assertAmount(String body, String jsonPath, String expected) {
        Object raw = com.jayway.jsonpath.JsonPath.read(body, jsonPath);
        if (raw instanceof java.util.List<?> list) {
            assertThat(list).as("%s", jsonPath).hasSize(1);
            raw = list.get(0);
        }
        assertThat(new BigDecimal(raw.toString()))
                .as("%s", jsonPath)
                .isEqualByComparingTo(new BigDecimal(expected));
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }
}
