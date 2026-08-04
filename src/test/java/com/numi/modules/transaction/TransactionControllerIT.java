package com.numi.modules.transaction;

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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
class TransactionControllerIT {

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
    /** Para escribir saltándose JPA y comprobar que las constraints aguantan solas. */
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String token;
    private String mercadoId;   // EXPENSE
    private String salarioId;   // INCOME

    @BeforeEach
    void setUp() throws Exception {
        userRepository.deleteAll();
        token = registerAndGetToken("kevin@numi.app");
        mercadoId = findCategory(token, "Mercado");
        salarioId = findCategory(token, "Salario");
    }

    // ============================================================
    //  Crear
    // ============================================================

    @Nested
    @DisplayName("POST /transactions")
    class Create {

        @Test
        @DisplayName("sin token -> 401")
        void requiresAuthentication() throws Exception {
            mockMvc.perform(post(TX)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(tx(mercadoId, "45000.00", LocalDate.now(), "Mercado"))))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("el tipo se deriva de la categoría: no se envía")
        void derivesTypeFromCategory() throws Exception {
            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(tx(mercadoId, "45000.00", LocalDate.now(), "Mercado de la semana"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.type").value("EXPENSE"))
                    .andExpect(jsonPath("$.category.name").value("Mercado"));

            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(tx(salarioId, "3200000.00", LocalDate.now(), "Nómina julio"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.type").value("INCOME"));
        }

        @Test
        @DisplayName("mandar 'type' contradictorio en el cuerpo no tiene efecto")
        void ignoresTypeInPayload() throws Exception {
            // El DTO no lo lleva. Este test fija la conducta: si alguien lo añade,
            // se pone rojo y obliga a decidir qué manda, si el campo o la categoría.
            Map<String, Object> payload = new HashMap<>(tx(mercadoId, "45000.00", LocalDate.now(), "Mercado"));
            payload.put("type", "INCOME");

            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(payload)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.type").value("EXPENSE"));
        }

        @Test
        @DisplayName("la divisa sale de las preferencias, no del cliente")
        void snapshotsCurrencyFromPreferences() throws Exception {
            Map<String, Object> payload = new HashMap<>(tx(mercadoId, "45000.00", LocalDate.now(), "Mercado"));
            payload.put("currency", "EUR");   // intento de imponerla

            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(payload)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.currency").value("COP"));
        }

        @Test
        @DisplayName("el origen es MANUAL y el cliente no puede falsearlo")
        void forcesManualSource() throws Exception {
            Map<String, Object> payload = new HashMap<>(tx(mercadoId, "45000.00", LocalDate.now(), "Mercado"));
            payload.put("source", "RECURRING");

            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(payload)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.source").value("MANUAL"))
                    .andExpect(jsonPath("$.sourceReferenceId").doesNotExist());
        }

        @Test
        @DisplayName("importe cero o negativo -> 400")
        void rejectsNonPositiveAmount() throws Exception {
            for (String bad : new String[]{"0", "-100.00"}) {
                mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json(tx(mercadoId, bad, LocalDate.now(), "Mercado"))))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.errors[0].field").value("amount"));
            }
        }

        @Test
        @DisplayName("importe con más decimales de los que caben -> 400, no redondeo silencioso")
        void rejectsTooManyDecimals() throws Exception {
            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(tx(mercadoId, "100.123456", LocalDate.now(), "Mercado"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("amount"));
        }

        @Test
        @DisplayName("categoría de otro usuario -> 404")
        void rejectsForeignCategory() throws Exception {
            String otherToken = registerAndGetToken("otra@numi.app");
            String theirCategory = findCategory(otherToken, "Mercado");

            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(tx(theirCategory, "45000.00", LocalDate.now(), "Mercado"))))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        }

        @Test
        @DisplayName("categoría archivada -> 422")
        void rejectsArchivedCategory() throws Exception {
            String ropa = findCategory(token, "Ropa");
            mockMvc.perform(delete(CATEGORIES + "/" + ropa).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(tx(ropa, "80000.00", LocalDate.now(), "Camisa"))))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("BUSINESS_RULE_VIOLATION"));
        }

        @Test
        @DisplayName("acepta fecha futura: sirve para agendar")
        void allowsFutureDate() throws Exception {
            mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(tx(mercadoId, "1200000.00", LocalDate.now().plusMonths(1), "Arriendo agosto"))))
                    .andExpect(status().isCreated());
        }
    }

    // ============================================================
    //  Precisión monetaria
    // ============================================================

    @Nested
    @DisplayName("Precisión monetaria")
    class MoneyPrecision {

        @Test
        @DisplayName("NUMERIC(19,4) conserva los decimales sin error de coma flotante")
        void preservesDecimalsExactly() throws Exception {
            // 0.1 + 0.2 en double da 0.30000000000000004. Con BigDecimal/NUMERIC no.
            create(mercadoId, "0.10", LocalDate.now(), "a");
            create(mercadoId, "0.20", LocalDate.now(), "b");

            assertAmount(summary(), "totalExpense", "0.30");
        }

        @Test
        @DisplayName("aguanta importes grandes sin desbordar")
        void handlesLargeAmounts() throws Exception {
            create(salarioId, "999999999999.9999", LocalDate.now(), "Lotería");

            assertAmount(summary(), "totalIncome", "999999999999.9999");
        }

        @Test
        @DisplayName("el importe se guarda positivo; el signo lo aporta el tipo")
        void storesAmountAlwaysPositive() throws Exception {
            create(mercadoId, "45000.00", LocalDate.now(), "Mercado");

            assertThat(transactionRepository.findAll())
                    .singleElement()
                    .satisfies(t -> {
                        assertThat(t.getAmount()).isPositive();
                        assertThat(t.signedAmount()).isNegative();   // el signo se deriva
                    });
        }
    }

    // ============================================================
    //  Filtros y paginación
    // ============================================================

    @Nested
    @DisplayName("GET /transactions")
    class Search {

        @BeforeEach
        void seed() throws Exception {
            create(mercadoId, "45000.00", LocalDate.of(2026, 7, 1), "Mercado semana 1");
            create(mercadoId, "52000.00", LocalDate.of(2026, 7, 8), "Mercado semana 2");
            create(salarioId, "3200000.00", LocalDate.of(2026, 7, 15), "Nómina julio");
            create(salarioId, "3200000.00", LocalDate.of(2026, 6, 15), "Nómina junio");
        }

        @Test
        @DisplayName("por defecto: los más recientes primero")
        void defaultsToNewestFirst() throws Exception {
            mockMvc.perform(get(TX).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(4))
                    .andExpect(jsonPath("$.content[0].transactionDate").value("2026-07-15"))
                    .andExpect(jsonPath("$.content[3].transactionDate").value("2026-06-15"));
        }

        @Test
        @DisplayName("filtra por rango de fechas")
        void filtersByDateRange() throws Exception {
            mockMvc.perform(get(TX + "?from=2026-07-01&to=2026-07-31").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.totalElements").value(3));
        }

        @Test
        @DisplayName("filtra por tipo y por categoría")
        void filtersByTypeAndCategory() throws Exception {
            mockMvc.perform(get(TX + "?type=INCOME").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.totalElements").value(2));

            mockMvc.perform(get(TX + "?categoryId=" + mercadoId).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.totalElements").value(2));
        }

        @Test
        @DisplayName("filtra por rango de importe")
        void filtersByAmountRange() throws Exception {
            mockMvc.perform(get(TX + "?minAmount=50000&maxAmount=100000").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].description").value("Mercado semana 2"));
        }

        @Test
        @DisplayName("busca texto sin distinguir mayúsculas")
        void searchesDescriptionIgnoringCase() throws Exception {
            mockMvc.perform(get(TX).param("search", "NÓMINA").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.totalElements").value(2));

            mockMvc.perform(get(TX).param("search", "semana").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.totalElements").value(2));
        }

        @Test
        @DisplayName("un search en blanco no filtra nada")
        void blankSearchIsNoFilter() throws Exception {
            // .param() y no "?search=%20%20" en la plantilla de URL: MockMvc
            // re-codifica la plantilla y el %20 llegaría como literal "%20".
            mockMvc.perform(get(TX).param("search", "   ").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.totalElements").value(4));
        }

        @Test
        @DisplayName("un '%' buscado es texto, no comodín")
        void escapesLikeWildcards() throws Exception {
            create(mercadoId, "10000.00", LocalDate.of(2026, 7, 20), "Descuento 50% en carnes");

            // Sin escapar, "50%" sería el patrón '%50%%' y traería cualquier
            // descripción que contenga "50" — incluido "52000"... y todo lo demás.
            mockMvc.perform(get(TX).param("search", "50%").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].description").value("Descuento 50% en carnes"));

            // Y un '_' tampoco hace de comodín de un carácter.
            mockMvc.perform(get(TX).param("search", "M_rcado").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        @DisplayName("combina filtros con AND")
        void combinesFilters() throws Exception {
            mockMvc.perform(get(TX + "?type=EXPENSE&from=2026-07-05&search=mercado")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].description").value("Mercado semana 2"));
        }

        @Test
        @DisplayName("pagina")
        void paginates() throws Exception {
            mockMvc.perform(get(TX + "?page=0&size=2").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.content.length()").value(2))
                    .andExpect(jsonPath("$.totalElements").value(4))
                    .andExpect(jsonPath("$.totalPages").value(2))
                    .andExpect(jsonPath("$.first").value(true))
                    .andExpect(jsonPath("$.last").value(false));
        }

        @Test
        @DisplayName("ordena por importe")
        void sortsByAmount() throws Exception {
            mockMvc.perform(get(TX + "?sort=amount,asc").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.content[0].description").value("Mercado semana 1"));
        }

        @Test
        @DisplayName("ordenar por un campo no permitido -> 422, no 500")
        void rejectsUnknownSortField() throws Exception {
            mockMvc.perform(get(TX + "?sort=user.passwordHash,asc").header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("BUSINESS_RULE_VIOLATION"));
        }

        @Test
        @DisplayName("rango de fechas invertido -> 422, no una lista vacía engañosa")
        void rejectsInvertedDateRange() throws Exception {
            mockMvc.perform(get(TX + "?from=2026-07-31&to=2026-07-01").header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("BUSINESS_RULE_VIOLATION"));
        }

        @Test
        @DisplayName("el tamaño de página está topado")
        void capsPageSize() throws Exception {
            mockMvc.perform(get(TX + "?size=5000").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.size").value(100));
        }

        @Test
        @DisplayName("solo devuelve los movimientos del dueño del token")
        void isolatesUsers() throws Exception {
            String otherToken = registerAndGetToken("otra@numi.app");

            mockMvc.perform(get(TX).header("Authorization", "Bearer " + otherToken))
                    .andExpect(jsonPath("$.totalElements").value(0));
        }
    }

    // ============================================================
    //  Summary
    // ============================================================

    @Nested
    @DisplayName("GET /transactions/summary")
    class Summary {

        @Test
        @DisplayName("suma ingresos, gastos y neto")
        void computesTotals() throws Exception {
            create(salarioId, "3200000.00", LocalDate.of(2026, 7, 15), "Nómina");
            create(mercadoId, "45000.00", LocalDate.of(2026, 7, 1), "Mercado");
            create(mercadoId, "52000.00", LocalDate.of(2026, 7, 8), "Mercado");

            String body = mockMvc.perform(get(TX + "/summary")
                            .param("from", "2026-07-01").param("to", "2026-07-31")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.transactionCount").value(3))
                    .andReturn().getResponse().getContentAsString();

            assertAmount(body, "totalIncome", "3200000");
            assertAmount(body, "totalExpense", "97000");
            assertAmount(body, "net", "3103000");
        }

        @Test
        @DisplayName("sin movimientos devuelve ceros, no null")
        void returnsZerosWhenEmpty() throws Exception {
            // SUM sobre cero filas da NULL en SQL: sin COALESCE esto sería un 500.
            mockMvc.perform(get(TX + "/summary").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalIncome").value(0))
                    .andExpect(jsonPath("$.totalExpense").value(0))
                    .andExpect(jsonPath("$.net").value(0))
                    .andExpect(jsonPath("$.transactionCount").value(0));
        }

        @Test
        @DisplayName("el neto es negativo si se gastó más de lo que entró")
        void netGoesNegative() throws Exception {
            create(salarioId, "100000.00", LocalDate.now(), "Ingreso");
            create(mercadoId, "150000.00", LocalDate.now(), "Gasto");

            assertAmount(summary(), "net", "-50000");
        }

        @Test
        @DisplayName("no mezcla los totales de otro usuario")
        void isolatesUsers() throws Exception {
            create(salarioId, "100000.00", LocalDate.now(), "Mío");

            String otherToken = registerAndGetToken("otra@numi.app");
            mockMvc.perform(get(TX + "/summary").header("Authorization", "Bearer " + otherToken))
                    .andExpect(jsonPath("$.totalIncome").value(0));
        }
    }

    // ============================================================
    //  Editar y borrar
    // ============================================================

    @Nested
    @DisplayName("PUT y DELETE /transactions/{id}")
    class UpdateAndDelete {

        @Test
        @DisplayName("cambiar de categoría cambia el tipo")
        void changingCategoryChangesType() throws Exception {
            String id = create(mercadoId, "45000.00", LocalDate.now(), "Algo");

            mockMvc.perform(put(TX + "/" + id).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(tx(salarioId, "45000.00", LocalDate.now(), "Era un ingreso"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.type").value("INCOME"))
                    .andExpect(jsonPath("$.category.name").value("Salario"));
        }

        @Test
        @DisplayName("se puede editar un movimiento cuya categoría se archivó después")
        void allowsEditingWithArchivedOwnCategory() throws Exception {
            String ropa = findCategory(token, "Ropa");
            String id = create(ropa, "80000.00", LocalDate.now(), "Camisa");

            mockMvc.perform(delete(CATEGORIES + "/" + ropa).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            // Corregir la errata no debería obligar a recategorizar un gasto viejo.
            mockMvc.perform(put(TX + "/" + id).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(tx(ropa, "80000.00", LocalDate.now(), "Camisa azul"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.description").value("Camisa azul"))
                    .andExpect(jsonPath("$.category.archivedAt").exists());
        }

        @Test
        @DisplayName("pero no se puede mover HACIA una categoría archivada")
        void rejectsMovingIntoArchivedCategory() throws Exception {
            String ropa = findCategory(token, "Ropa");
            String id = create(mercadoId, "45000.00", LocalDate.now(), "Algo");

            mockMvc.perform(delete(CATEGORIES + "/" + ropa).header("Authorization", "Bearer " + token));

            mockMvc.perform(put(TX + "/" + id).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(tx(ropa, "45000.00", LocalDate.now(), "Algo"))))
                    .andExpect(status().isUnprocessableContent());
        }

        @Test
        @DisplayName("la divisa no se puede cambiar: es un hecho histórico")
        void currencyIsImmutable() throws Exception {
            String id = create(mercadoId, "45000.00", LocalDate.now(), "Algo");

            Map<String, Object> payload = new HashMap<>(tx(mercadoId, "45000.00", LocalDate.now(), "Algo"));
            payload.put("currency", "EUR");

            mockMvc.perform(put(TX + "/" + id).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(payload)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.currency").value("COP"));
        }

        @Test
        @DisplayName("no se puede editar el movimiento de otro -> 404")
        void cannotEditOthersTransaction() throws Exception {
            String id = create(mercadoId, "45000.00", LocalDate.now(), "Mío");
            String otherToken = registerAndGetToken("otra@numi.app");

            mockMvc.perform(put(TX + "/" + id).header("Authorization", "Bearer " + otherToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(tx(findCategory(otherToken, "Mercado"), "1.00", LocalDate.now(), "Hackeado"))))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("borra de verdad: un movimiento que no ocurrió no deja rastro")
        void deletesForReal() throws Exception {
            String id = create(mercadoId, "45000.00", LocalDate.now(), "Error");

            mockMvc.perform(delete(TX + "/" + id).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            assertThat(transactionRepository.findById(UUID.fromString(id))).isEmpty();
            mockMvc.perform(get(TX + "/" + id).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("no se puede borrar el movimiento de otro -> 404 y sigue vivo")
        void cannotDeleteOthersTransaction() throws Exception {
            String id = create(mercadoId, "45000.00", LocalDate.now(), "Mío");
            String otherToken = registerAndGetToken("otra@numi.app");

            mockMvc.perform(delete(TX + "/" + id).header("Authorization", "Bearer " + otherToken))
                    .andExpect(status().isNotFound());

            assertThat(transactionRepository.findById(UUID.fromString(id))).isPresent();
        }
    }

    // ============================================================
    //  Integridad de nivel motor
    // ============================================================

    @Nested
    @DisplayName("Integridad garantizada por el motor")
    class DatabaseIntegrity {

        /**
         * Estos dos casos no se alcanzan por HTTP: la API deriva el tipo de la
         * categoría y archiva en vez de borrar. Se prueban igualmente porque son
         * la red que protege el historial de un script, una migración futura o un
         * psql a mano — sitios donde no hay servicio que valide nada.
         */

        @Test
        @DisplayName("borrar una categoría con movimientos: la FK es RESTRICT")
        void categoryWithTransactionsCannotBeHardDeleted() throws Exception {
            create(mercadoId, "45000.00", LocalDate.now(), "Mercado");

            assertThatThrownBy(() -> jdbcTemplate.update(
                    "DELETE FROM categories WHERE id = ?::uuid", mercadoId))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        @DisplayName("un movimiento cuyo tipo contradiga a su categoría: la FK compuesta lo impide")
        void transactionTypeCannotContradictItsCategory() throws Exception {
            var user = userRepository.findByEmailIgnoringCase("kevin@numi.app").orElseThrow();

            // 'Mercado' es EXPENSE. Se intenta colar un INCOME sobre ella saltándose
            // la aplicación entera. fk_transactions_category_type lo rechaza.
            assertThatThrownBy(() -> jdbcTemplate.update("""
                    INSERT INTO transactions
                        (user_id, category_id, type, amount, currency, transaction_date, description, source)
                    VALUES (?::uuid, ?::uuid, 'INCOME', 1000, 'COP', CURRENT_DATE, 'Contradiccion', 'MANUAL')
                    """, user.getId().toString(), mercadoId))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        @DisplayName("un importe negativo: lo impide el CHECK")
        void negativeAmountIsRejectedByCheck() throws Exception {
            var user = userRepository.findByEmailIgnoringCase("kevin@numi.app").orElseThrow();

            assertThatThrownBy(() -> jdbcTemplate.update("""
                    INSERT INTO transactions
                        (user_id, category_id, type, amount, currency, transaction_date, description, source)
                    VALUES (?::uuid, ?::uuid, 'EXPENSE', -1000, 'COP', CURRENT_DATE, 'Negativo', 'MANUAL')
                    """, user.getId().toString(), mercadoId))
                    .isInstanceOf(DataIntegrityViolationException.class);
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
        for (JsonNode node : objectMapper.readTree(body)) {
            if (name.equals(node.get("name").asString())) {
                return node.get("id").asString();
            }
        }
        throw new AssertionError("No se encontró la categoría '" + name + "'");
    }

    private String create(String categoryId, String amount, LocalDate date, String description) throws Exception {
        String body = mockMvc.perform(post(TX).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(tx(categoryId, amount, date, description))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asString();
    }

    private Map<String, Object> tx(String categoryId, String amount, LocalDate date, String description) {
        return Map.of(
                "categoryId", categoryId,
                "amount", new BigDecimal(amount),
                "transactionDate", date.toString(),
                "description", description);
    }

    private String summary() throws Exception {
        return mockMvc.perform(get(TX + "/summary").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    /**
     * Compara importes por VALOR, no por equals().
     * <p>
     * new BigDecimal("0.3000").equals(new BigDecimal("0.3")) es false: equals()
     * de BigDecimal mira la escala. Un jsonPath().value(new BigDecimal(...))
     * falla por eso aunque el número sea el correcto, y el mensaje
     * ("expected 0.3000 but was 0.3") hace pensar en un bug de precisión que no
     * existe. compareTo es lo que hay que usar.
     */
    private void assertAmount(String body, String field, String expected) {
        BigDecimal actual = new BigDecimal(objectMapper.readTree(body).get(field).asString());
        assertThat(actual)
                .as("%s", field)
                .isEqualByComparingTo(new BigDecimal(expected));
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }
}
