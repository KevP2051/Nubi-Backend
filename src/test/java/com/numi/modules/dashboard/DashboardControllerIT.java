package com.numi.modules.dashboard;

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
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class DashboardControllerIT {

    private static final String DASHBOARD = "/api/v1/dashboard";
    private static final String TX = "/api/v1/transactions";
    private static final String CATEGORIES = "/api/v1/categories";
    private static final String PREFERENCES = "/api/v1/users/me/preferences";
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
    private String salarioId;

    @BeforeEach
    void setUp() throws Exception {
        userRepository.deleteAll();
        token = registerAndGetToken("kevin@numi.app");
        mercadoId = findCategory("Mercado", "EXPENSE");
        salarioId = findCategory("Salario", "INCOME");
    }

    @Nested
    @DisplayName("Balance actual")
    class Balance {

        @Test
        @DisplayName("sin token -> 401")
        void requiresAuthentication() throws Exception {
            mockMvc.perform(get(DASHBOARD)).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("ingresos menos gastos")
        void computesBalance() throws Exception {
            createTx(salarioId, "3200000.00", today().minusDays(5), "Nómina");
            createTx(mercadoId, "450000.00", today().minusDays(2), "Mercado");

            assertAmount(balance(), "$.current", "2750000");
        }

        @Test
        @DisplayName("los movimientos FUTUROS no cuentan en el balance actual")
        void ignoresFutureTransactions() throws Exception {
            createTx(salarioId, "3200000.00", today().minusDays(5), "Nómina");
            createTx(mercadoId, "1200000.00", today().plusMonths(1), "Arriendo agosto");

            String body = balance();

            assertAmount(body, "$.current", "3200000");
            assertAmount(body, "$.scheduledFuture", "-1200000");
            assertAmount(body, "$.projected", "2000000");
        }

        @Test
        @DisplayName("un movimiento de HOY sí cuenta")
        void includesToday() throws Exception {
            createTx(salarioId, "100000.00", today(), "Hoy");

            assertAmount(balance(), "$.current", "100000");
        }

        @Test
        @DisplayName("el balance puede ser negativo")
        void allowsNegativeBalance() throws Exception {
            createTx(mercadoId, "500000.00", today().minusDays(1), "Gasto");

            assertAmount(balance(), "$.current", "-500000");
        }

        @Test
        @DisplayName("sin movimientos, cero y no null")
        void zeroWhenEmpty() throws Exception {
            String body = balance();
            assertAmount(body, "$.current", "0");
            assertAmount(body, "$.scheduledFuture", "0");
        }
    }

    @Nested
    @DisplayName("Semana")
    class Week {

        @Test
        @DisplayName("respeta weekStartDay = MONDAY")
        void weekStartsMonday() throws Exception {
            String body = weeklySummary();

            LocalDate from = LocalDate.parse(readString(body, "$.from"));
            assertThat(from.getDayOfWeek()).isEqualTo(java.time.DayOfWeek.MONDAY);
            assertThat(LocalDate.parse(readString(body, "$.to")).getDayOfWeek())
                    .isEqualTo(java.time.DayOfWeek.SUNDAY);
        }

        @Test
        @DisplayName("con weekStartDay = SUNDAY el rango cambia")
        void weekStartsSunday() throws Exception {
            setWeekStart("SUNDAY");

            String body = weeklySummary();
            assertThat(LocalDate.parse(readString(body, "$.from")).getDayOfWeek())
                    .isEqualTo(java.time.DayOfWeek.SUNDAY);
            assertThat(LocalDate.parse(readString(body, "$.to")).getDayOfWeek())
                    .isEqualTo(java.time.DayOfWeek.SATURDAY);
        }

        @Test
        @DisplayName("compara con la semana anterior")
        void comparesWithPreviousWeek() throws Exception {
            createTx(mercadoId, "100000.00", today(), "Esta semana");
            // minusWeeks(1), no minusDays(8): con la semana empezando el lunes, minusDays(8) caía en la semana equivocada un día de cada siete
            createTx(mercadoId, "200000.00", today().minusWeeks(1), "La anterior");

            String body = weeklySummary();
            assertAmount(body, "$.expense", "100000");
            assertAmount(body, "$.vsPrevious.previousExpense", "200000");
            assertAmount(body, "$.vsPrevious.expenseChangePercent", "-50.00");
        }

        @Test
        @DisplayName("sin datos previos, el porcentaje es null y no infinito")
        void nullPercentWithoutPreviousData() throws Exception {
            createTx(mercadoId, "100000.00", today(), "Esta semana");

            mockMvc.perform(get(DASHBOARD + "/weekly-summary").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.vsPrevious.expenseChangePercent").doesNotExist());
        }
    }

    @Nested
    @DisplayName("Mes y categorías")
    class MonthAndCategories {

        @Test
        @DisplayName("compara con el mes anterior")
        void comparesWithPreviousMonth() throws Exception {
            LocalDate thisMonth = today().withDayOfMonth(15);
            LocalDate lastMonth = thisMonth.minusMonths(1);

            createTx(mercadoId, "300000.00", thisMonth, "Este mes");
            createTx(mercadoId, "200000.00", lastMonth, "Mes pasado");

            String body = mockMvc.perform(get(DASHBOARD + "/monthly-summary")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            assertAmount(body, "$.expense", "300000");
            assertAmount(body, "$.vsPrevious.previousExpense", "200000");
            assertAmount(body, "$.vsPrevious.expenseChangePercent", "50.00");
        }

        @Test
        @DisplayName("el desglose sale ordenado de mayor a menor")
        void categoriesSortedDescending() throws Exception {
            String restaurantes = findCategory("Restaurantes", "EXPENSE");
            createTx(mercadoId, "100000.00", today(), "Poco");
            createTx(restaurantes, "500000.00", today(), "Mucho");

            mockMvc.perform(get(DASHBOARD + "/spending-by-category")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].name").value("Restaurantes"))
                    .andExpect(jsonPath("$[1].name").value("Mercado"));
        }

        @Test
        @DisplayName("el porcentaje se calcula sobre el total, no sobre lo que devuelve limit")
        void percentIsOverGrandTotal() throws Exception {
            String restaurantes = findCategory("Restaurantes", "EXPENSE");
            String transporte = findCategory("Transporte", "EXPENSE");

            createTx(restaurantes, "500000.00", today(), "a");
            createTx(mercadoId, "300000.00", today(), "b");
            createTx(transporte, "200000.00", today(), "c");

            String body = mockMvc.perform(get(DASHBOARD + "/spending-by-category?limit=1")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.length()").value(1))
                    .andReturn().getResponse().getContentAsString();

            assertAmount(body, "$[0].percentOfTotal", "50.00");
        }

        @Test
        @DisplayName("rango invertido -> 422")
        void rejectsInvertedRange() throws Exception {
            mockMvc.perform(get(DASHBOARD + "/spending-by-category?from=2026-12-31&to=2026-01-01")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnprocessableContent());
        }
    }

    @Nested
    @DisplayName("GET /dashboard")
    class Overview {

        @Test
        @DisplayName("una pantalla, una petición: trae todos los bloques")
        void returnsEverything() throws Exception {
            createTx(salarioId, "3200000.00", today().minusDays(3), "Nómina");
            createTx(mercadoId, "450000.00", today().minusDays(1), "Mercado");

            mockMvc.perform(get(DASHBOARD).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.today").isNotEmpty())
                    .andExpect(jsonPath("$.currency").value("COP"))
                    .andExpect(jsonPath("$.balance.current").isNotEmpty())
                    .andExpect(jsonPath("$.month").isNotEmpty())
                    .andExpect(jsonPath("$.week").isNotEmpty())
                    .andExpect(jsonPath("$.topExpenseCategories").isArray())
                    .andExpect(jsonPath("$.savingsGoals").isArray())
                    .andExpect(jsonPath("$.upcoming").isArray())
                    .andExpect(jsonPath("$.recentActivity").isArray())
                    .andExpect(jsonPath("$.unreadNotifications").value(0))
                    .andExpect(jsonPath("$.pendingOccurrences").value(0));
        }

        @Test
        @DisplayName("sin presupuesto, budget viene null y NO revienta")
        void nullBudgetWhenNoneDefined() throws Exception {
            mockMvc.perform(get(DASHBOARD).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.budget").doesNotExist());
        }

        @Test
        @DisplayName("con presupuesto, informa del progreso del TOPE GENERAL")
        void reportsBudgetProgress() throws Exception {
            LocalDate today = today();
            String budgetId = createBudget(today.getYear(), today.getMonthValue(), "1000000.00");
            addLimit(budgetId, mercadoId, "500000.00");
            createTx(mercadoId, "450000.00", today, "Mercado");

            // $.budget.status es el del TOPE GENERAL, no de la categoría (eso está en su propio tracking)
            String body = mockMvc.perform(get(DASHBOARD).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.budget").isNotEmpty())
                    .andExpect(jsonPath("$.budget.status").value("OK"))
                    .andExpect(jsonPath("$.budget.exceededCategories").value(0))
                    .andReturn().getResponse().getContentAsString();

            assertAmount(body, "$.budget.spent", "450000");
            assertAmount(body, "$.budget.usedPercent", "45.00");
        }

        @Test
        @DisplayName("cuenta las categorías que se pasaron de su límite")
        void countsExceededCategories() throws Exception {
            LocalDate today = today();
            String budgetId = createBudget(today.getYear(), today.getMonthValue(), "5000000.00");
            addLimit(budgetId, mercadoId, "100000.00");
            createTx(mercadoId, "150000.00", today, "Me pasé");

            mockMvc.perform(get(DASHBOARD).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.budget.status").value("OK"))
                    .andExpect(jsonPath("$.budget.exceededCategories").value(1));
        }

        @Test
        @DisplayName("un dashboard vacío no falla")
        void emptyDashboardWorks() throws Exception {
            mockMvc.perform(get(DASHBOARD).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.balance.current").value(0))
                    .andExpect(jsonPath("$.recentActivity").isEmpty());
        }
    }

    @Test
    @DisplayName("el dashboard no mezcla datos de otros usuarios")
    void isolatesUsers() throws Exception {
        createTx(salarioId, "3200000.00", today(), "Mío");

        String otherToken = registerAndGetToken("otra@numi.app");

        String body = mockMvc.perform(get(DASHBOARD + "/balance")
                        .header("Authorization", "Bearer " + otherToken))
                .andReturn().getResponse().getContentAsString();

        assertAmount(body, "$.current", "0");
    }

    private String registerAndGetToken(String email) throws Exception {
        String body = mockMvc.perform(post(REGISTER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", PASSWORD, "fullName", "Persona"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("accessToken").asString();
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

    private void createTx(String categoryId, String amount, LocalDate date, String description) throws Exception {
        mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("categoryId", categoryId, "amount", new BigDecimal(amount),
                                "transactionDate", date.toString(), "description", description))))
                .andExpect(status().isCreated());
    }

    private String createBudget(int year, int month, String totalLimit) throws Exception {
        String body = mockMvc.perform(post("/api/v1/budgets").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("year", year, "month", month,
                                "totalLimit", new BigDecimal(totalLimit)))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asString();
    }

    private void addLimit(String budgetId, String categoryId, String amount) throws Exception {
        mockMvc.perform(post("/api/v1/budgets/" + budgetId + "/categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("categoryId", categoryId, "limitAmount", new BigDecimal(amount)))))
                .andExpect(status().isCreated());
    }

    private void setWeekStart(String weekStartDay) throws Exception {
        Map<String, Object> prefs = new HashMap<>();
        prefs.put("currency", "COP");
        prefs.put("locale", "es-CO");
        prefs.put("timezone", "America/Bogota");
        prefs.put("weekStartDay", weekStartDay);
        prefs.put("monthStartDay", 1);
        prefs.put("theme", "SYSTEM");

        mockMvc.perform(put(PREFERENCES).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(prefs)))
                .andExpect(status().isOk());
    }

    /** Hoy en la zona del usuario: LocalDate.now() a secas usa la zona de la JVM (UTC en CI) y desfasaba el balance de noche. */
    private LocalDate today() {
        return LocalDate.now(ZoneId.of("America/Bogota"));
    }

    private String balance() throws Exception {
        return mockMvc.perform(get(DASHBOARD + "/balance").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private String weeklySummary() throws Exception {
        return mockMvc.perform(get(DASHBOARD + "/weekly-summary").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private String readString(String body, String jsonPath) {
        return com.jayway.jsonpath.JsonPath.read(body, jsonPath).toString();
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
