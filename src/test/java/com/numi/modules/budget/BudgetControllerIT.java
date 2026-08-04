package com.numi.modules.budget;

import com.numi.TestcontainersConfiguration;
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
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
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
class BudgetControllerIT {

    private static final String BUDGETS = "/api/v1/budgets";
    private static final String PLANS = "/api/v1/monthly-plans";
    private static final String TX = "/api/v1/transactions";
    private static final String CATEGORIES = "/api/v1/categories";
    private static final String NOTIFICATIONS = "/api/v1/notifications";
    private static final String REGISTER = "/api/v1/auth/register";
    private static final String PASSWORD = "unaClaveSegura123";

    /** Fijo en el pasado: YearMonth.now() haría los tests depender del día de ejecución. */
    private static final YearMonth PERIOD = YearMonth.of(2026, 3);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;

    private String token;
    private String mercadoId;
    private String restaurantesId;
    private String salarioId;

    @BeforeEach
    void setUp() throws Exception {
        userRepository.deleteAll();
        token = registerAndGetToken("kevin@numi.app");
        mercadoId = findCategory(token, "Mercado");
        restaurantesId = findCategory(token, "Restaurantes");
        salarioId = findCategory(token, "Salario");
    }

    @Nested
    @DisplayName("CRUD de presupuestos")
    class Crud {

        @Test
        @DisplayName("sin token -> 401")
        void requiresAuthentication() throws Exception {
            mockMvc.perform(get(BUDGETS)).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("crea con tope general")
        void createsBudget() throws Exception {
            mockMvc.perform(post(BUDGETS).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(budget(2026, 3, "2000000.00"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.year").value(2026))
                    .andExpect(jsonPath("$.month").value(3))
                    .andExpect(jsonPath("$.categoryLimits").isEmpty());
        }

        @Test
        @DisplayName("el tope general es opcional: se puede presupuestar solo por categorías")
        void allowsBudgetWithoutTotalLimit() throws Exception {
            Map<String, Object> body = new HashMap<>();
            body.put("year", 2026);
            body.put("month", 3);

            mockMvc.perform(post(BUDGETS).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(body)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.totalLimit").doesNotExist());
        }

        @Test
        @DisplayName("dos presupuestos para el mismo mes -> 409")
        void rejectsDuplicatePeriod() throws Exception {
            createBudget(2026, 3, "2000000.00");

            mockMvc.perform(post(BUDGETS).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(budget(2026, 3, "3000000.00"))))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("RESOURCE_CONFLICT"));
        }

        @Test
        @DisplayName("mes 13 -> 400")
        void rejectsInvalidMonth() throws Exception {
            mockMvc.perform(post(BUDGETS).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(budget(2026, 13, "2000000.00"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }

        @Test
        @DisplayName("mes sin presupuesto -> 404")
        void returnsNotFoundForMissingPeriod() throws Exception {
            mockMvc.perform(get(BUDGETS + "/2026/3").header("Authorization", "Bearer " + token))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        }

        @Test
        @DisplayName("totalLimit null quita el tope general")
        void removesTotalLimitWithNull() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");

            Map<String, Object> body = new HashMap<>();
            body.put("totalLimit", null);

            mockMvc.perform(put(BUDGETS + "/" + id).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(body)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalLimit").doesNotExist());
        }

        @Test
        @DisplayName("borrar el presupuesto NO borra los movimientos del mes")
        void deletingBudgetKeepsTransactions() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");
            addLimit(id, mercadoId, "500000.00", null);
            createTransaction(mercadoId, "45000.00", LocalDate.of(2026, 3, 5), "Mercado");

            mockMvc.perform(delete(BUDGETS + "/" + id).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            mockMvc.perform(get(TX).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.totalElements").value(1));
        }
    }

    @Nested
    @DisplayName("Límites por categoría")
    class Limits {

        @Test
        @DisplayName("solo se puede limitar una categoría de GASTO")
        void rejectsIncomeCategory() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");

            mockMvc.perform(post(BUDGETS + "/" + id + "/categories")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(limit(salarioId, "500000.00", null))))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("BUSINESS_RULE_VIOLATION"));
        }

        @Test
        @DisplayName("la misma categoría dos veces -> 409")
        void rejectsDuplicateCategory() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");
            addLimit(id, mercadoId, "500000.00", null);

            mockMvc.perform(post(BUDGETS + "/" + id + "/categories")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(limit(mercadoId, "600000.00", null))))
                    .andExpect(status().isConflict());
        }

        @Test
        @DisplayName("el umbral por defecto es 80")
        void defaultsThresholdTo80() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");

            mockMvc.perform(post(BUDGETS + "/" + id + "/categories")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(limit(mercadoId, "500000.00", null))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.alertThresholdPercent").value(80));
        }

        @Test
        @DisplayName("límite cero o negativo -> 400")
        void rejectsNonPositiveLimit() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");

            mockMvc.perform(post(BUDGETS + "/" + id + "/categories")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(limit(mercadoId, "0", null))))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("los límites que suman más que el tope general dan aviso, no error")
        void warnsWhenLimitsExceedTotal() throws Exception {
            String id = createBudget(2026, 3, "500000.00");
            addLimit(id, mercadoId, "400000.00", null);
            addLimit(id, restaurantesId, "300000.00", null);

            mockMvc.perform(get(BUDGETS + "/2026/3").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.warnings").isNotEmpty())
                    .andExpect(jsonPath("$.categoryLimits.length()").value(2));
        }
    }

    @Nested
    @DisplayName("Seguimiento")
    class Tracking {

        @Test
        @DisplayName("una categoría con límite y sin gasto es un cero, no un hueco")
        void showsZeroForUnusedCategory() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");
            addLimit(id, mercadoId, "500000.00", null);

            mockMvc.perform(get(BUDGETS + "/2026/3/tracking").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.categories.length()").value(1))
                    .andExpect(jsonPath("$.categories[0].spent").value(0))
                    .andExpect(jsonPath("$.categories[0].status").value("OK"));
        }

        @Test
        @DisplayName("el gasto se calcula en vivo desde los movimientos")
        void computesSpendingFromTransactions() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");
            addLimit(id, mercadoId, "500000.00", null);

            createTransaction(mercadoId, "120000.00", LocalDate.of(2026, 3, 5), "Mercado 1");
            createTransaction(mercadoId, "80000.00", LocalDate.of(2026, 3, 12), "Mercado 2");

            String body = tracking();
            assertAmount(body, "$.categories[0].spent", "200000");
            assertAmount(body, "$.categories[0].remaining", "300000");
            assertAmount(body, "$.categories[0].usedPercent", "40.00");
            assertThat(Integer.parseInt(readString(body, "$.categories[0].transactionCount"))).isEqualTo(2);
        }

        @Test
        @DisplayName("los estados siguen al umbral: OK -> WARNING -> EXCEEDED")
        void transitionsThroughStates() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");
            addLimit(id, mercadoId, "100000.00", null);   // umbral 80% = 80.000

            createTransaction(mercadoId, "50000.00", LocalDate.of(2026, 3, 1), "Mitad");
            assertThat(readString(tracking(), "$.categories[0].status")).isEqualTo("OK");

            createTransaction(mercadoId, "35000.00", LocalDate.of(2026, 3, 2), "Hasta 85%");
            assertThat(readString(tracking(), "$.categories[0].status")).isEqualTo("WARNING");

            createTransaction(mercadoId, "20000.00", LocalDate.of(2026, 3, 3), "Pasado");
            String body = tracking();
            assertThat(readString(body, "$.categories[0].status")).isEqualTo("EXCEEDED");
            assertAmount(body, "$.categories[0].remaining", "-5000");
        }

        @Test
        @DisplayName("exceder el límite NO impide registrar el gasto")
        void exceedingDoesNotBlockTransactions() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");
            addLimit(id, mercadoId, "100000.00", null);
            createTransaction(mercadoId, "100000.00", LocalDate.of(2026, 3, 1), "Al límite");

            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(tx(mercadoId, "50000.00", LocalDate.of(2026, 3, 2), "Me pasé"))))
                    .andExpect(status().isCreated());

            assertThat(readString(tracking(), "$.categories[0].status")).isEqualTo("EXCEEDED");
        }

        @Test
        @DisplayName("pasarse del límite crea el aviso en el acto, no solo en el job diario")
        void exceedingNotifiesImmediately() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");
            addLimit(id, mercadoId, "100000.00", null);

            createTransaction(mercadoId, "150000.00", LocalDate.of(2026, 3, 1), "Me pasé");

            // el listener corre en AFTER_COMMIT (REQUIRES_NEW); no basta con mirar el tracking, hay que ver la notificación
            String body = mockMvc.perform(get(NOTIFICATIONS)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            assertThat(readString(body, "$.content[0].type")).isEqualTo("BUDGET_EXCEEDED");
        }

        @Test
        @DisplayName("un umbral personalizado cambia cuándo avisa")
        void respectsCustomThreshold() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");
            addLimit(id, mercadoId, "100000.00", (short) 50);

            createTransaction(mercadoId, "55000.00", LocalDate.of(2026, 3, 1), "55%");

            assertThat(readString(tracking(), "$.categories[0].status")).isEqualTo("WARNING");
        }

        @Test
        @DisplayName("no cuenta los movimientos de otros meses")
        void ignoresOtherPeriods() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");
            addLimit(id, mercadoId, "500000.00", null);

            createTransaction(mercadoId, "100000.00", LocalDate.of(2026, 2, 28), "Mes anterior");
            createTransaction(mercadoId, "100000.00", LocalDate.of(2026, 4, 1), "Mes siguiente");
            createTransaction(mercadoId, "50000.00", LocalDate.of(2026, 3, 15), "Este mes");

            assertAmount(tracking(), "$.categories[0].spent", "50000");
        }

        @Test
        @DisplayName("incluye los movimientos del primer y último día del mes")
        void includesBoundaryDays() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");
            addLimit(id, mercadoId, "500000.00", null);

            createTransaction(mercadoId, "10000.00", LocalDate.of(2026, 3, 1), "Primer día");
            createTransaction(mercadoId, "10000.00", LocalDate.of(2026, 3, 31), "Último día");

            assertAmount(tracking(), "$.categories[0].spent", "20000");
        }

        @Test
        @DisplayName("los ingresos no cuentan como gasto")
        void ignoresIncome() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");
            addLimit(id, mercadoId, "500000.00", null);

            createTransaction(salarioId, "3200000.00", LocalDate.of(2026, 3, 15), "Nómina");
            createTransaction(mercadoId, "50000.00", LocalDate.of(2026, 3, 15), "Mercado");

            String body = tracking();
            assertAmount(body, "$.categories[0].spent", "50000");
            assertAmount(body, "$.overall.spent", "50000");
        }

        @Test
        @DisplayName("el gasto en categorías SIN límite se expone aparte")
        void reportsUnbudgetedSpending() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");
            addLimit(id, mercadoId, "500000.00", null);

            createTransaction(mercadoId, "100000.00", LocalDate.of(2026, 3, 5), "Con límite");
            createTransaction(restaurantesId, "300000.00", LocalDate.of(2026, 3, 6), "Sin límite");

            String body = tracking();
            assertAmount(body, "$.unbudgetedSpending", "300000");
            assertAmount(body, "$.overall.spent", "400000");
        }

        @Test
        @DisplayName("borrar un movimiento se refleja al instante: no hay contador que arreglar")
        void reflectsDeletedTransactions() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");
            addLimit(id, mercadoId, "500000.00", null);

            String txId = createTransaction(mercadoId, "400000.00", LocalDate.of(2026, 3, 5), "Error");
            assertAmount(tracking(), "$.categories[0].spent", "400000");

            mockMvc.perform(delete(TX + "/" + txId).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            assertAmount(tracking(), "$.categories[0].spent", "0");
        }

        @Test
        @DisplayName("recategorizar un movimiento mueve el gasto de una categoría a otra")
        void reflectsRecategorization() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");
            addLimit(id, mercadoId, "500000.00", null);
            addLimit(id, restaurantesId, "500000.00", null);

            String txId = createTransaction(mercadoId, "100000.00", LocalDate.of(2026, 3, 5), "Mal clasificado");

            mockMvc.perform(put(TX + "/" + txId).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(tx(restaurantesId, "100000.00", LocalDate.of(2026, 3, 5), "Era restaurante"))))
                    .andExpect(status().isOk());

            String body = tracking();
            assertAmount(body, "$.categories[?(@.categoryName == 'Mercado')].spent", "0");
            assertAmount(body, "$.categories[?(@.categoryName == 'Restaurantes')].spent", "100000");
        }

        @Test
        @DisplayName("sin tope general, overall viene null")
        void omitsOverallWhenNoTotalLimit() throws Exception {
            Map<String, Object> body = new HashMap<>();
            body.put("year", 2026);
            body.put("month", 3);
            String id = objectMapper.readTree(mockMvc.perform(post(BUDGETS)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(body)))
                    .andReturn().getResponse().getContentAsString()).get("id").asString();

            addLimit(id, mercadoId, "500000.00", null);

            mockMvc.perform(get(BUDGETS + "/2026/3/tracking").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.overall").doesNotExist())
                    .andExpect(jsonPath("$.categories.length()").value(1));
        }

        @Test
        @DisplayName("los días del período salen bien (marzo tiene 31)")
        void reportsPeriodDays() throws Exception {
            createBudget(2026, 3, "2000000.00");

            mockMvc.perform(get(BUDGETS + "/2026/3/tracking").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.daysInPeriod").value(31))
                    .andExpect(jsonPath("$.periodStart").value("2026-03-01"))
                    .andExpect(jsonPath("$.periodEnd").value("2026-03-31"));
        }

        @Test
        @DisplayName("febrero de un año bisiesto tiene 29 días")
        void handlesLeapFebruary() throws Exception {
            createBudget(2028, 2, "2000000.00");

            mockMvc.perform(get(BUDGETS + "/2028/2/tracking").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.daysInPeriod").value(29))
                    .andExpect(jsonPath("$.periodEnd").value("2028-02-29"));
        }
    }

    @Nested
    @DisplayName("Copiar y generar")
    class CopyAndGenerate {

        @Test
        @DisplayName("copia los límites de otro mes")
        void copiesLimitsFromAnotherMonth() throws Exception {
            String march = createBudget(2026, 3, "2000000.00");
            addLimit(march, mercadoId, "500000.00", (short) 70);
            addLimit(march, restaurantesId, "300000.00", null);

            String april = createBudget(2026, 4, null);

            String body = mockMvc.perform(post(BUDGETS + "/" + april + "/copy-from/2026/3")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.categoryLimits.length()").value(2))
                    .andExpect(jsonPath("$.categoryLimits[?(@.categoryName == 'Mercado')].alertThresholdPercent")
                            .value(70))
                    .andReturn().getResponse().getContentAsString();

            assertAmount(body, "$.totalLimit", "2000000");
        }

        @Test
        @DisplayName("copiar sobre un presupuesto que ya tiene límites -> 422")
        void refusesToCopyOverExistingLimits() throws Exception {
            String march = createBudget(2026, 3, "2000000.00");
            addLimit(march, mercadoId, "500000.00", null);

            String april = createBudget(2026, 4, "2000000.00");
            addLimit(april, restaurantesId, "300000.00", null);

            mockMvc.perform(post(BUDGETS + "/" + april + "/copy-from/2026/3")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnprocessableContent());
        }

        @Test
        @DisplayName("genera el presupuesto desde el plan del mes")
        void generatesBudgetFromPlan() throws Exception {
            String planId = createPlan(2026, 3, "3200000.00", "2000000.00", "1000000.00");
            addPlanItem(planId, mercadoId, "800000.00");
            addPlanItem(planId, restaurantesId, "400000.00");
            addPlanItem(planId, salarioId, "3200000.00");   // ingreso: debe ignorarse

            String body = syncFromPlan(2026, 3)
                    .andExpect(jsonPath("$.categoryLimits.length()").value(2))
                    .andReturn().getResponse().getContentAsString();

            assertAmount(body, "$.totalLimit", "2000000");
        }

        @Test
        @DisplayName("generar sin plan -> 404")
        void requiresPlanToGenerate() throws Exception {
            mockMvc.perform(post(BUDGETS + "/from-plan/2026/3").header("Authorization", "Bearer " + token))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("sincronizar sobre un presupuesto existente lo pone al día")
        void syncsOverExistingBudget() throws Exception {
            createPlan(2026, 3, "3200000.00", "2000000.00", "1000000.00");
            createBudget(2026, 3, "1000000.00");

            String body = syncFromPlan(2026, 3).andReturn().getResponse().getContentAsString();
            assertAmount(body, "$.totalLimit", "2000000");
        }

        @Test
        @DisplayName("sincronizar es idempotente: no duplica, conserva umbrales y sigue al plan")
        void syncIsIdempotent() throws Exception {
            String planId = createPlan(2026, 3, "3200000.00", "2000000.00", "1000000.00");
            addPlanItem(planId, mercadoId, "800000.00");
            addPlanItem(planId, restaurantesId, "400000.00");

            String first = syncFromPlan(2026, 3)
                    .andExpect(jsonPath("$.categoryLimits.length()").value(2))
                    .andReturn().getResponse().getContentAsString();

            String budgetId = readString(first, "$.id");
            String mercadoLimitId =
                    readString(first, "$.categoryLimits[?(@.categoryName == 'Mercado')].id");
            mockMvc.perform(put(BUDGETS + "/" + budgetId + "/categories/" + mercadoLimitId)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(limit(mercadoId, "800000.00", (short) 60))))
                    .andExpect(status().isOk());

            updatePlanItem(planId, planItemId(2026, 3, mercadoId), mercadoId, "900000.00");
            removePlanItem(planId, planItemId(2026, 3, restaurantesId));

            String second = syncFromPlan(2026, 3)
                    .andExpect(jsonPath("$.categoryLimits.length()").value(1))
                    .andExpect(jsonPath("$.categoryLimits[?(@.categoryName == 'Mercado')].alertThresholdPercent")
                            .value(60))
                    .andReturn().getResponse().getContentAsString();

            assertAmount(second, "$.categoryLimits[?(@.categoryName == 'Mercado')].limitAmount", "900000");
        }
    }

    @Nested
    @DisplayName("Aislamiento")
    class Isolation {

        @Test
        @DisplayName("el presupuesto de otro usuario -> 404")
        void otherUsersBudgetIsNotFound() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");
            String otherToken = registerAndGetToken("otra@numi.app");

            mockMvc.perform(put(BUDGETS + "/" + id).header("Authorization", "Bearer " + otherToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("totalLimit", new BigDecimal("1")))))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("el gasto de otro usuario no cuenta en mi seguimiento")
        void trackingIgnoresOtherUsersSpending() throws Exception {
            String id = createBudget(2026, 3, "2000000.00");
            addLimit(id, mercadoId, "500000.00", null);

            String otherToken = registerAndGetToken("otra@numi.app");
            String theirMercado = findCategory(otherToken, "Mercado");
            mockMvc.perform(post(TX).header("Authorization", "Bearer " + otherToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(tx(theirMercado, "999999.00", LocalDate.of(2026, 3, 5), "Suyo"))))
                    .andExpect(status().isCreated());

            assertAmount(tracking(), "$.categories[0].spent", "0");
        }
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
        for (JsonNode n : objectMapper.readTree(body)) {
            if (name.equals(n.get("name").asString())) {
                return n.get("id").asString();
            }
        }
        throw new AssertionError("No se encontró la categoría " + name);
    }

    private String createBudget(int year, int month, String totalLimit) throws Exception {
        String body = mockMvc.perform(post(BUDGETS).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(budget(year, month, totalLimit))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asString();
    }

    private void addLimit(String budgetId, String categoryId, String amount, Short threshold) throws Exception {
        mockMvc.perform(post(BUDGETS + "/" + budgetId + "/categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(limit(categoryId, amount, threshold))))
                .andExpect(status().isCreated());
    }

    private String createPlan(int year, int month, String income, String expense, String savings) throws Exception {
        String body = mockMvc.perform(post(PLANS).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "year", year, "month", month,
                                "expectedIncome", new BigDecimal(income),
                                "expectedExpense", new BigDecimal(expense),
                                "expectedSavings", new BigDecimal(savings)))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asString();
    }

    private void addPlanItem(String planId, String categoryId, String amount) throws Exception {
        mockMvc.perform(post(PLANS + "/" + planId + "/items").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("categoryId", categoryId, "expectedAmount", new BigDecimal(amount)))))
                .andExpect(status().isCreated());
    }

    private void updatePlanItem(String planId, String itemId, String categoryId, String amount) throws Exception {
        mockMvc.perform(put(PLANS + "/" + planId + "/items/" + itemId).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("categoryId", categoryId, "expectedAmount", new BigDecimal(amount)))))
                .andExpect(status().isOk());
    }

    private void removePlanItem(String planId, String itemId) throws Exception {
        mockMvc.perform(delete(PLANS + "/" + planId + "/items/" + itemId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
    }

    private String planItemId(int year, int month, String categoryId) throws Exception {
        String body = mockMvc.perform(get(PLANS + "/%d/%d".formatted(year, month))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        for (JsonNode item : objectMapper.readTree(body).get("items")) {
            if (item.get("categoryId").asString().equals(categoryId)) {
                return item.get("id").asString();
            }
        }
        throw new AssertionError("El plan no tiene línea para la categoría " + categoryId);
    }

    private ResultActions syncFromPlan(int year, int month) throws Exception {
        return mockMvc.perform(post(BUDGETS + "/from-plan/%d/%d".formatted(year, month))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private String createTransaction(String categoryId, String amount, LocalDate date, String description)
            throws Exception {
        String body = mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(tx(categoryId, amount, date, description))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asString();
    }

    private String tracking() throws Exception {
        return mockMvc.perform(get(BUDGETS + "/%d/%d/tracking".formatted(PERIOD.getYear(), PERIOD.getMonthValue()))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private Map<String, Object> budget(int year, int month, String totalLimit) {
        Map<String, Object> map = new HashMap<>();
        map.put("year", year);
        map.put("month", month);
        if (totalLimit != null) {
            map.put("totalLimit", new BigDecimal(totalLimit));
        }
        return map;
    }

    private Map<String, Object> limit(String categoryId, String amount, Short threshold) {
        Map<String, Object> map = new HashMap<>();
        map.put("categoryId", categoryId);
        map.put("limitAmount", new BigDecimal(amount));
        if (threshold != null) {
            map.put("alertThresholdPercent", threshold);
        }
        return map;
    }

    private Map<String, Object> tx(String categoryId, String amount, LocalDate date, String description) {
        return Map.of("categoryId", categoryId, "amount", new BigDecimal(amount),
                "transactionDate", date.toString(), "description", description);
    }

    /** Un path con filtro {@code (?(...))} devuelve lista aunque solo case uno, así que se desenvuelve. */
    private Object read(String body, String jsonPath) {
        Object raw = com.jayway.jsonpath.JsonPath.read(body, jsonPath);
        if (raw instanceof java.util.List<?> list) {
            assertThat(list).as("%s debería casar exactamente un valor", jsonPath).hasSize(1);
            return list.get(0);
        }
        return raw;
    }

    private String readString(String body, String jsonPath) {
        return read(body, jsonPath).toString();
    }

    /** Compara importes por VALOR: equals() de BigDecimal mira la escala. */
    private void assertAmount(String body, String jsonPath, String expected) {
        assertThat(new BigDecimal(read(body, jsonPath).toString()))
                .as("%s", jsonPath)
                .isEqualByComparingTo(new BigDecimal(expected));
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }
}
