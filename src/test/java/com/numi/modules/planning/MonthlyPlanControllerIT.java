package com.numi.modules.planning;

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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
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
class MonthlyPlanControllerIT {

    private static final String PLANS = "/api/v1/monthly-plans";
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
    @DisplayName("CRUD de planificaciones")
    class Crud {

        @Test
        @DisplayName("sin token -> 401")
        void requiresAuthentication() throws Exception {
            mockMvc.perform(get(PLANS)).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("crea con los totales dados y sin estado que mantener")
        void createsPlanFromTotals() throws Exception {
            String body = mockMvc.perform(post(PLANS).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(plan(2026, 3, "3200000.00", "2000000.00", "1000000.00"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.year").value(2026))
                    .andExpect(jsonPath("$.month").value(3))
                    .andExpect(jsonPath("$.status").doesNotExist())
                    .andExpect(jsonPath("$.updatedAt").exists())
                    .andExpect(jsonPath("$.warnings").isEmpty())
                    .andReturn().getResponse().getContentAsString();

            assertAmount(body, "$.projectedBalance", "1200000");   // 3.2M - 2M
        }

        @Test
        @DisplayName("dos planes para el mismo mes -> 409")
        void rejectsDuplicatePeriod() throws Exception {
            createPlan(2026, 3, "3200000.00", "2000000.00", "1000000.00");

            mockMvc.perform(post(PLANS).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(plan(2026, 3, "1.00", "1.00", "1.00"))))
                    .andExpect(status().isConflict());
        }

        @Test
        @DisplayName("importes negativos -> 400")
        void rejectsNegativeAmounts() throws Exception {
            mockMvc.perform(post(PLANS).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(plan(2026, 3, "-100.00", "2000000.00", "0"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("expectedIncome"));
        }

        @Test
        @DisplayName("planificar cero ingresos es válido (un mes sabático)")
        void allowsZeroAmounts() throws Exception {
            mockMvc.perform(post(PLANS).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(plan(2026, 3, "0", "500000.00", "0"))))
                    .andExpect(status().isCreated());
        }

        @Test
        @DisplayName("mes sin plan -> 404")
        void returnsNotFoundForMissingPeriod() throws Exception {
            mockMvc.perform(get(PLANS + "/2026/3").header("Authorization", "Bearer " + token))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("filtra el listado por año")
        void filtersListByYear() throws Exception {
            createPlan(2026, 3, "1000.00", "500.00", "100.00");
            createPlan(2026, 4, "1000.00", "500.00", "100.00");
            createPlan(2027, 1, "1000.00", "500.00", "100.00");

            mockMvc.perform(get(PLANS + "?year=2026").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.length()").value(2));

            mockMvc.perform(get(PLANS).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.length()").value(3));
        }
    }

    @Nested
    @DisplayName("Advertencias de coherencia")
    class Warnings {

        @Test
        @DisplayName("avisa si el ahorro previsto no cabe en lo que sobra, pero NO bloquea")
        void warnsWhenSavingsExceedProjectedBalance() throws Exception {
            mockMvc.perform(post(PLANS).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(plan(2026, 3, "3200000.00", "3000000.00", "1000000.00"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.warnings.length()").value(1));
        }

    }

    @Nested
    @DisplayName("El total sale de las líneas")
    class DerivedTotals {

        @Test
        @DisplayName("sin totales, el plan se arma sumando las líneas que se manden")
        void derivesTotalsFromItems() throws Exception {
            Map<String, Object> body = plan(2026, 3, null, null, null);
            body.put("items", List.of(
                    item(mercadoId, "800000.00"),
                    item(restaurantesId, "400000.00"),
                    item(salarioId, "3000000.00")));

            String response = mockMvc.perform(post(PLANS).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(body)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.items.length()").value(3))
                    .andReturn().getResponse().getContentAsString();

            assertAmount(response, "$.expectedExpense", "1200000");   // 800k + 400k
            assertAmount(response, "$.expectedIncome", "3000000");
            assertAmount(response, "$.expectedSavings", "1800000");   // lo que sobra, por defecto
        }

        @Test
        @DisplayName("con totales por encima de las líneas, el margen se respeta")
        void keepsMarginAboveItems() throws Exception {
            Map<String, Object> body = plan(2026, 3, "3000000.00", "2000000.00", "0");
            body.put("items", List.of(item(mercadoId, "800000.00")));

            String response = mockMvc.perform(post(PLANS).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(body)))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();

            assertAmount(response, "$.expectedExpense", "2000000");
        }

        @Test
        @DisplayName("una línea que supera el total lo sube, en vez de dar aviso")
        void raisesTotalInsteadOfWarning() throws Exception {
            String id = createPlan(2026, 3, "3200000.00", "1000000.00", "0");
            addItem(id, mercadoId, "800000.00");
            addItem(id, restaurantesId, "500000.00");   // 1.3M > 1M previsto

            String body = mockMvc.perform(get(PLANS + "/2026/3").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.warnings").isEmpty())
                    .andReturn().getResponse().getContentAsString();

            assertAmount(body, "$.expectedExpense", "1300000");
        }

        @Test
        @DisplayName("quitar una línea no baja el total: el margen es del usuario")
        void removingAnItemKeepsTheTotal() throws Exception {
            String id = createPlan(2026, 3, "3200000.00", "1000000.00", "0");
            String itemId = addItem(id, mercadoId, "1500000.00");   // sube el total a 1.5M

            mockMvc.perform(delete(PLANS + "/" + id + "/items/" + itemId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            String body = mockMvc.perform(get(PLANS + "/2026/3").header("Authorization", "Bearer " + token))
                    .andReturn().getResponse().getContentAsString();
            assertAmount(body, "$.expectedExpense", "1500000");
        }

        @Test
        @DisplayName("un plan se edita siempre: ya no hay estado que lo congele")
        void plansAreAlwaysEditable() throws Exception {
            String id = createPlan(2026, 3, "3200000.00", "2000000.00", "1000000.00");

            String body = mockMvc.perform(put(PLANS + "/" + id).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(update("4000000.00", "2000000.00", "1000000.00"))))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            assertAmount(body, "$.expectedIncome", "4000000");

            mockMvc.perform(delete(PLANS + "/" + id).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());
        }
    }

    @Nested
    @DisplayName("Líneas del plan")
    class Items {

        @Test
        @DisplayName("el tipo se deriva de la categoría")
        void derivesTypeFromCategory() throws Exception {
            String id = createPlan(2026, 3, "3200000.00", "2000000.00", "1000000.00");

            mockMvc.perform(post(PLANS + "/" + id + "/items").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(item(mercadoId, "800000.00"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.type").value("EXPENSE"))
                    .andExpect(jsonPath("$.categoryName").value("Mercado"));

            mockMvc.perform(post(PLANS + "/" + id + "/items").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(item(salarioId, "3200000.00"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.type").value("INCOME"));
        }

        @Test
        @DisplayName("la misma categoría dos veces en un plan -> 409")
        void rejectsDuplicateCategory() throws Exception {
            String id = createPlan(2026, 3, "3200000.00", "2000000.00", "1000000.00");
            addItem(id, mercadoId, "800000.00");

            mockMvc.perform(post(PLANS + "/" + id + "/items").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(item(mercadoId, "900000.00"))))
                    .andExpect(status().isConflict());
        }

        @Test
        @DisplayName("la categoría de otro usuario -> 404")
        void rejectsForeignCategory() throws Exception {
            String id = createPlan(2026, 3, "3200000.00", "2000000.00", "1000000.00");
            String otherToken = registerAndGetToken("otra@numi.app");
            String theirCategory = findCategory(otherToken, "Mercado");

            mockMvc.perform(post(PLANS + "/" + id + "/items").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(item(theirCategory, "800000.00"))))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("quita una línea")
        void removesItem() throws Exception {
            String id = createPlan(2026, 3, "3200000.00", "2000000.00", "1000000.00");
            String itemId = addItem(id, mercadoId, "800000.00");

            mockMvc.perform(delete(PLANS + "/" + id + "/items/" + itemId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            mockMvc.perform(get(PLANS + "/2026/3").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.items").isEmpty());
        }
    }

    @Nested
    @DisplayName("Plan contra realidad")
    class Execution {

        @Test
        @DisplayName("compara lo previsto con lo que pasó")
        void comparesPlanWithReality() throws Exception {
            createPlan(2026, 3, "3200000.00", "2000000.00", "1200000.00");

            createTransaction(salarioId, "3200000.00", LocalDate.of(2026, 3, 15), "Nómina");
            createTransaction(mercadoId, "900000.00", LocalDate.of(2026, 3, 5), "Mercado");
            createTransaction(restaurantesId, "600000.00", LocalDate.of(2026, 3, 10), "Restaurantes");

            String body = execution(2026, 3);

            assertAmount(body, "$.income.expected", "3200000");
            assertAmount(body, "$.income.actual", "3200000");
            assertAmount(body, "$.income.deviation", "0");
            assertAmount(body, "$.income.achievementPercent", "100.00");

            assertAmount(body, "$.expense.expected", "2000000");
            assertAmount(body, "$.expense.actual", "1500000");
            assertAmount(body, "$.expense.deviation", "-500000");   // negativo = gastó menos de lo previsto

            assertAmount(body, "$.savings.actual", "1700000");
        }

        @Test
        @DisplayName("sin ítems, no hay desglose por categoría")
        void omitsCategoryBreakdownWithoutItems() throws Exception {
            createPlan(2026, 3, "3200000.00", "2000000.00", "1200000.00");
            createTransaction(mercadoId, "900000.00", LocalDate.of(2026, 3, 5), "Mercado");

            mockMvc.perform(get(PLANS + "/2026/3/execution").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.byCategory").isEmpty());
        }

        @Test
        @DisplayName("con ítems, compara categoría a categoría")
        void comparesByCategory() throws Exception {
            String id = createPlan(2026, 3, "3200000.00", "2000000.00", "1200000.00");
            addItem(id, mercadoId, "800000.00");
            addItem(id, restaurantesId, "400000.00");

            createTransaction(mercadoId, "900000.00", LocalDate.of(2026, 3, 5), "Me pasé");

            String body = execution(2026, 3);

            assertAmount(body, "$.byCategory[?(@.categoryName == 'Mercado')].actual", "900000");
            assertAmount(body, "$.byCategory[?(@.categoryName == 'Mercado')].deviation", "100000");
            assertAmount(body, "$.byCategory[?(@.categoryName == 'Mercado')].achievementPercent", "112.50");

            assertAmount(body, "$.byCategory[?(@.categoryName == 'Restaurantes')].actual", "0");
        }

        @Test
        @DisplayName("achievementPercent es null si lo previsto era cero, no infinito")
        void nullPercentWhenExpectedIsZero() throws Exception {
            createPlan(2026, 3, "0", "2000000.00", "0");
            createTransaction(salarioId, "500000.00", LocalDate.of(2026, 3, 15), "Ingreso inesperado");

            String body = mockMvc.perform(get(PLANS + "/2026/3/execution")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.income.achievementPercent").doesNotExist())
                    .andReturn().getResponse().getContentAsString();

            assertAmount(body, "$.income.actual", "500000");
        }

        @Test
        @DisplayName("solo cuenta los movimientos del mes planificado")
        void ignoresOtherPeriods() throws Exception {
            createPlan(2026, 3, "3200000.00", "2000000.00", "1200000.00");

            createTransaction(mercadoId, "100000.00", LocalDate.of(2026, 2, 28), "Febrero");
            createTransaction(mercadoId, "100000.00", LocalDate.of(2026, 4, 1), "Abril");
            createTransaction(mercadoId, "50000.00", LocalDate.of(2026, 3, 15), "Marzo");

            assertAmount(execution(2026, 3), "$.expense.actual", "50000");
        }

        @Test
        @DisplayName("un mes sin movimientos da ceros, no null")
        void returnsZerosForEmptyMonth() throws Exception {
            createPlan(2026, 3, "3200000.00", "2000000.00", "1200000.00");

            String body = execution(2026, 3);
            assertAmount(body, "$.income.actual", "0");
            assertAmount(body, "$.expense.actual", "0");
            assertAmount(body, "$.savings.actual", "0");
        }
    }

    @Test
    @DisplayName("el plan de otro usuario no aparece ni se puede tocar")
    void isolatesUsers() throws Exception {
        String id = createPlan(2026, 3, "3200000.00", "2000000.00", "1000000.00");
        String otherToken = registerAndGetToken("otra@numi.app");

        mockMvc.perform(get(PLANS).header("Authorization", "Bearer " + otherToken))
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(get(PLANS + "/2026/3").header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete(PLANS + "/" + id).header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());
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

    private String createPlan(int year, int month, String income, String expense, String savings) throws Exception {
        String body = mockMvc.perform(post(PLANS).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(plan(year, month, income, expense, savings))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asString();
    }

    private String addItem(String planId, String categoryId, String amount) throws Exception {
        String body = mockMvc.perform(post(PLANS + "/" + planId + "/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(item(categoryId, amount))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asString();
    }

    private void createTransaction(String categoryId, String amount, LocalDate date, String description)
            throws Exception {
        mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("categoryId", categoryId, "amount", new BigDecimal(amount),
                                "transactionDate", date.toString(), "description", description))))
                .andExpect(status().isCreated());
    }

    private String execution(int year, int month) throws Exception {
        return mockMvc.perform(get(PLANS + "/%d/%d/execution".formatted(year, month))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    /** HashMap y no Map.of: los totales en null significan "derívalo de las líneas". */
    private Map<String, Object> plan(int year, int month, String income, String expense, String savings) {
        Map<String, Object> map = new HashMap<>();
        map.put("year", year);
        map.put("month", month);
        map.put("expectedIncome", income == null ? null : new BigDecimal(income));
        map.put("expectedExpense", expense == null ? null : new BigDecimal(expense));
        map.put("expectedSavings", savings == null ? null : new BigDecimal(savings));
        return map;
    }

    private Map<String, Object> update(String income, String expense, String savings) {
        Map<String, Object> map = new HashMap<>();
        map.put("expectedIncome", new BigDecimal(income));
        map.put("expectedExpense", new BigDecimal(expense));
        map.put("expectedSavings", new BigDecimal(savings));
        return map;
    }

    private Map<String, Object> item(String categoryId, String amount) {
        return Map.of("categoryId", categoryId, "expectedAmount", new BigDecimal(amount));
    }

    /** Compara importes por VALOR: equals() de BigDecimal mira la escala. */
    private void assertAmount(String body, String jsonPath, String expected) {
        Object raw = com.jayway.jsonpath.JsonPath.read(body, jsonPath);
        if (raw instanceof java.util.List<?> list) {
            assertThat(list).as("%s debería casar exactamente un valor", jsonPath).hasSize(1);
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
