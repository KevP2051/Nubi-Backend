package com.numi.modules.template;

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
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class TemplateControllerIT {

    private static final String TEMPLATES = "/api/v1/templates";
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
    @Autowired
    private TransactionRepository transactionRepository;

    private String token;
    private String viviendaId;
    private String serviciosId;
    private String suscripcionesId;

    @BeforeEach
    void setUp() throws Exception {
        userRepository.deleteAll();
        token = registerAndGetToken("kevin@numi.app");
        viviendaId = findCategory("Vivienda");
        serviciosId = findCategory("Servicios");
        suscripcionesId = findCategory("Suscripciones");
    }

    // ============================================================
    //  dryRun — lo que hace segura la operación
    // ============================================================

    @Nested
    @DisplayName("dryRun")
    class DryRun {

        @Test
        @DisplayName("devuelve lo que crearía SIN escribir nada")
        void simulatesWithoutWriting() throws Exception {
            String id = createTemplate("Gastos fijos");
            addItem(id, viviendaId, "1200000.00", "Arriendo", (short) 1);
            addItem(id, suscripcionesId, "45000.00", "Netflix", (short) 5);

            String body = mockMvc.perform(post(TEMPLATES + "/" + id + "/apply")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(apply(2026, 8, "TRANSACTIONS", true, null))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.dryRun").value(true))
                    .andExpect(jsonPath("$.applied.length()").value(2))
                    // Sin id: aún no existe nada.
                    .andExpect(jsonPath("$.applied[0].createdId").doesNotExist())
                    .andReturn().getResponse().getContentAsString();

            assertAmount(body, "$.totalExpense", "1245000");

            // Lo importante: la BD está intacta.
            assertThat(transactionRepository.count()).isZero();
        }

        @Test
        @DisplayName("sin dryRun crea los movimientos de verdad")
        void appliesForReal() throws Exception {
            String id = createTemplate("Gastos fijos");
            addItem(id, viviendaId, "1200000.00", "Arriendo", (short) 1);
            addItem(id, suscripcionesId, "45000.00", "Netflix", (short) 5);

            mockMvc.perform(post(TEMPLATES + "/" + id + "/apply")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(apply(2026, 8, "TRANSACTIONS", false, null))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.dryRun").value(false))
                    .andExpect(jsonPath("$.applied[0].createdId").isNotEmpty());

            assertThat(transactionRepository.findAll())
                    .hasSize(2)
                    .allSatisfy(t -> assertThat(t.getSource().name()).isEqualTo("TEMPLATE"));
        }
    }

    // ============================================================
    //  Fechas e importes
    // ============================================================

    @Nested
    @DisplayName("Fechas e importes")
    class DatesAndAmounts {

        @Test
        @DisplayName("cada ítem cae en su día del mes destino")
        void placesItemsOnTheirDay() throws Exception {
            String id = createTemplate("Gastos fijos");
            addItem(id, viviendaId, "1200000.00", "Arriendo", (short) 1);
            addItem(id, suscripcionesId, "45000.00", "Netflix", (short) 5);

            String body = applyTemplate(id, 2026, 8, "TRANSACTIONS", false, null);

            assertThat(read(body, "$.applied[?(@.description == 'Arriendo')].date")).isEqualTo("2026-08-01");
            assertThat(read(body, "$.applied[?(@.description == 'Netflix')].date")).isEqualTo("2026-08-05");
        }

        @Test
        @DisplayName("el día 31 se recorta al mes destino")
        void clampsDayToTargetMonth() throws Exception {
            String id = createTemplate("Fin de mes");
            addItem(id, viviendaId, "100000.00", "Cierre", (short) 31);

            // Abril tiene 30: cae el 30, ni falla ni salta a mayo.
            assertThat(read(applyTemplate(id, 2026, 4, "TRANSACTIONS", false, null),
                    "$.applied[0].date")).isEqualTo("2026-04-30");

            // Febrero de un año normal: el 28.
            assertThat(read(applyTemplate(id, 2026, 2, "TRANSACTIONS", false, null),
                    "$.applied[0].date")).isEqualTo("2026-02-28");
        }

        @Test
        @DisplayName("un ítem sin importe fijo se OMITE si no se indica uno")
        void skipsItemWithoutAmount() throws Exception {
            String id = createTemplate("Gastos fijos");
            addItem(id, viviendaId, "1200000.00", "Arriendo", (short) 1);
            addItem(id, serviciosId, null, "Luz", (short) 10);   // varía cada mes

            String body = applyTemplate(id, 2026, 8, "TRANSACTIONS", false, null);

            // Se omite en vez de inventar una cifra o abortar toda la operación.
            assertThat(read(body, "$.applied.length()")).isEqualTo(1);
            assertThat(read(body, "$.skipped.length()")).isEqualTo(1);
            assertThat(read(body, "$.skipped[0].description")).isEqualTo("Luz");
            assertThat(transactionRepository.count()).isEqualTo(1);
        }

        @Test
        @DisplayName("el importe indicado al aplicar rellena el hueco")
        void usesProvidedAmount() throws Exception {
            String id = createTemplate("Gastos fijos");
            String itemId = addItem(id, serviciosId, null, "Luz", (short) 10);

            String body = applyTemplate(id, 2026, 8, "TRANSACTIONS", false,
                    Map.of(itemId, new BigDecimal("185000.00")));

            assertThat(read(body, "$.applied.length()")).isEqualTo(1);
            assertThat(read(body, "$.skipped.length()")).isEqualTo(0);
            assertThat(new BigDecimal(read(body, "$.applied[0].amount").toString()))
                    .isEqualByComparingTo(new BigDecimal("185000.00"));
        }

        @Test
        @DisplayName("el importe indicado gana al de la plantilla")
        void providedAmountOverridesFixed() throws Exception {
            String id = createTemplate("Gastos fijos");
            String itemId = addItem(id, suscripcionesId, "45000.00", "Netflix", (short) 5);

            // Netflix subió de precio este mes.
            String body = applyTemplate(id, 2026, 8, "TRANSACTIONS", false,
                    Map.of(itemId, new BigDecimal("52000.00")));

            assertThat(new BigDecimal(read(body, "$.applied[0].amount").toString()))
                    .isEqualByComparingTo(new BigDecimal("52000.00"));
        }
    }

    // ============================================================
    //  Aplicar a la planificación
    // ============================================================

    @Nested
    @DisplayName("target = MONTHLY_PLAN")
    class ApplyToPlan {

        @Test
        @DisplayName("rellena el plan sin tocar el balance")
        void fillsPlanWithoutTouchingBalance() throws Exception {
            createPlan(2026, 8);
            String id = createTemplate("Gastos fijos");
            addItem(id, viviendaId, "1200000.00", "Arriendo", (short) 1);
            addItem(id, suscripcionesId, "45000.00", "Netflix", (short) 5);

            mockMvc.perform(post(TEMPLATES + "/" + id + "/apply")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(apply(2026, 8, "MONTHLY_PLAN", false, null))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.applied.length()").value(2));

            mockMvc.perform(get(PLANS + "/2026/8").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.items.length()").value(2));

            // Un plan es un pronóstico: no mueve dinero.
            assertThat(transactionRepository.count()).isZero();
        }

        @Test
        @DisplayName("sin plan para ese mes -> 404")
        void requiresExistingPlan() throws Exception {
            String id = createTemplate("Gastos fijos");
            addItem(id, viviendaId, "1200000.00", "Arriendo", (short) 1);

            mockMvc.perform(post(TEMPLATES + "/" + id + "/apply")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(apply(2026, 8, "MONTHLY_PLAN", false, null))))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("si el plan ya tiene esa categoría, el ítem se omite y el resto se aplica")
        void skipsCategoryAlreadyInPlan() throws Exception {
            String planId = createPlan(2026, 8);
            mockMvc.perform(post(PLANS + "/" + planId + "/items").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("categoryId", viviendaId,
                                    "expectedAmount", new BigDecimal("1000000.00")))))
                    .andExpect(status().isCreated());

            String id = createTemplate("Gastos fijos");
            addItem(id, viviendaId, "1200000.00", "Arriendo", (short) 1);
            addItem(id, suscripcionesId, "45000.00", "Netflix", (short) 5);

            String body = applyTemplate(id, 2026, 8, "MONTHLY_PLAN", false, null);

            // Aplicar dos plantillas que comparten categoría es razonable:
            // abortar la segunda entera sería peor que omitir la línea.
            assertThat(read(body, "$.applied.length()")).isEqualTo(1);
            assertThat(read(body, "$.skipped.length()")).isEqualTo(1);
        }
    }

    // ============================================================
    //  CRUD
    // ============================================================

    @Nested
    @DisplayName("CRUD")
    class Crud {

        @Test
        @DisplayName("sin token -> 401")
        void requiresAuthentication() throws Exception {
            mockMvc.perform(get(TEMPLATES)).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("una plantilla de un solo ítem es válida: 'Netflix'")
        void singleItemTemplate() throws Exception {
            String id = createTemplate("Netflix");
            addItem(id, suscripcionesId, "45000.00", "Netflix", (short) 5);

            String body = mockMvc.perform(get(TEMPLATES + "/" + id).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.items.length()").value(1))
                    .andReturn().getResponse().getContentAsString();

            assertAmount(body, "$.fixedTotal", "45000");
        }

        @Test
        @DisplayName("cuenta cuántos ítems necesitan importe al aplicar")
        void reportsItemsRequiringAmount() throws Exception {
            String id = createTemplate("Gastos fijos");
            addItem(id, viviendaId, "1200000.00", "Arriendo", (short) 1);
            addItem(id, serviciosId, null, "Luz", (short) 10);
            addItem(id, serviciosId, null, "Agua", (short) 12);

            String body = mockMvc.perform(get(TEMPLATES + "/" + id).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.itemsRequiringAmount").value(2))
                    .andReturn().getResponse().getContentAsString();

            // fixedTotal solo suma los de importe fijo.
            assertAmount(body, "$.fixedTotal", "1200000");
        }

        @Test
        @DisplayName("nombre duplicado -> 409")
        void rejectsDuplicateName() throws Exception {
            createTemplate("Gastos fijos");

            mockMvc.perform(post(TEMPLATES).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("name", "GASTOS FIJOS"))))
                    .andExpect(status().isConflict());
        }

        @Test
        @DisplayName("aplicar una plantilla vacía -> 422")
        void rejectsEmptyTemplate() throws Exception {
            String id = createTemplate("Vacía");

            mockMvc.perform(post(TEMPLATES + "/" + id + "/apply")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(apply(2026, 8, "TRANSACTIONS", false, null))))
                    .andExpect(status().isUnprocessableContent());
        }

        @Test
        @DisplayName("la plantilla de otro usuario -> 404")
        void isolatesUsers() throws Exception {
            String id = createTemplate("Gastos fijos");
            String otherToken = registerAndGetToken("otra@numi.app");

            mockMvc.perform(get(TEMPLATES + "/" + id).header("Authorization", "Bearer " + otherToken))
                    .andExpect(status().isNotFound());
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

    private String findCategory(String name) throws Exception {
        String body = mockMvc.perform(get(CATEGORIES).header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString();
        for (JsonNode n : objectMapper.readTree(body)) {
            if (name.equals(n.get("name").asString()) && "EXPENSE".equals(n.get("type").asString())) {
                return n.get("id").asString();
            }
        }
        throw new AssertionError("No se encontró la categoría " + name);
    }

    private String createTemplate(String name) throws Exception {
        String body = mockMvc.perform(post(TEMPLATES).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", name))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asString();
    }

    private String addItem(String templateId, String categoryId, String amount,
                           String description, Short day) throws Exception {
        Map<String, Object> map = new HashMap<>();
        map.put("categoryId", categoryId);
        map.put("description", description);
        if (amount != null) {
            map.put("amount", new BigDecimal(amount));
        }
        if (day != null) {
            map.put("dayOfMonth", day);
        }

        String body = mockMvc.perform(post(TEMPLATES + "/" + templateId + "/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asString();
    }

    private String createPlan(int year, int month) throws Exception {
        String body = mockMvc.perform(post(PLANS).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("year", year, "month", month,
                                "expectedIncome", new BigDecimal("3200000.00"),
                                "expectedExpense", new BigDecimal("2000000.00"),
                                "expectedSavings", new BigDecimal("1000000.00")))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asString();
    }

    private String applyTemplate(String id, int year, int month, String target,
                                 boolean dryRun, Map<String, BigDecimal> amounts) throws Exception {
        return mockMvc.perform(post(TEMPLATES + "/" + id + "/apply")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(apply(year, month, target, dryRun, amounts))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private Map<String, Object> apply(int year, int month, String target,
                                      boolean dryRun, Map<String, BigDecimal> amounts) {
        Map<String, Object> map = new HashMap<>();
        map.put("year", year);
        map.put("month", month);
        map.put("target", target);
        map.put("dryRun", dryRun);
        if (amounts != null) {
            map.put("amounts", amounts);
        }
        return map;
    }

    /** Compara importes por VALOR: equals() de BigDecimal mira la escala. */
    private void assertAmount(String body, String jsonPath, String expected) {
        assertThat(new BigDecimal(read(body, jsonPath).toString()))
                .as("%s", jsonPath)
                .isEqualByComparingTo(new BigDecimal(expected));
    }

    private Object read(String body, String jsonPath) {
        Object raw = com.jayway.jsonpath.JsonPath.read(body, jsonPath);
        if (raw instanceof java.util.List<?> list && !jsonPath.endsWith("length()")) {
            assertThat(list).as("%s", jsonPath).hasSize(1);
            return list.get(0);
        }
        return raw;
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }
}
