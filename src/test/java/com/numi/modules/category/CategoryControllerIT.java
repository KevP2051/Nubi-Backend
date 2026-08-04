package com.numi.modules.category;

import com.numi.TestcontainersConfiguration;
import com.numi.modules.category.repository.CategoryRepository;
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
class CategoryControllerIT {

    private static final String CATEGORIES = "/api/v1/categories";
    private static final String REGISTER = "/api/v1/auth/register";
    private static final String PASSWORD = "unaClaveSegura123";

    /** Lo que siembran V4 + V14: 12 de gasto + 6 de ingreso. */
    private static final int DEFAULT_CATEGORY_COUNT = 18;
    private static final int DEFAULT_EXPENSE_COUNT = 12;
    private static final int DEFAULT_INCOME_COUNT = 6;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;

    private String token;

    @BeforeEach
    void setUp() throws Exception {
        userRepository.deleteAll();
        token = registerAndGetToken("kevin@numi.app");
    }

    @Nested
    @DisplayName("Provisión al registrarse")
    class Provisioning {

        @Test
        @DisplayName("un usuario nuevo nace con el catálogo por defecto copiado")
        void copiesDefaultCatalogOnRegister() throws Exception {
            mockMvc.perform(get(CATEGORIES).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(DEFAULT_CATEGORY_COUNT));
        }

        @Test
        @DisplayName("las copiadas son suyas: systemDefault=true pero con dueño")
        void copiesAreOwnedByTheUser() throws Exception {
            var user = userRepository.findByEmailIgnoringCase("kevin@numi.app").orElseThrow();

            assertThat(categoryRepository.countByUserId(user.getId())).isEqualTo(DEFAULT_CATEGORY_COUNT);
            assertThat(categoryRepository.search(user.getId(), null, false))
                    .allSatisfy(c -> {
                        assertThat(c.isSystemDefault()).isTrue();
                        assertThat(c.getUser().getId()).isEqualTo(user.getId());
                    });
        }

        @Test
        @DisplayName("cada usuario recibe su propia copia, no referencias compartidas")
        void eachUserGetsItsOwnCopy() throws Exception {
            String otherToken = registerAndGetToken("otra@numi.app");

            var mine = userRepository.findByEmailIgnoringCase("kevin@numi.app").orElseThrow();
            var theirs = userRepository.findByEmailIgnoringCase("otra@numi.app").orElseThrow();

            var myIds = categoryRepository.search(mine.getId(), null, false).stream().map(c -> c.getId()).toList();
            var theirIds = categoryRepository.search(theirs.getId(), null, false).stream().map(c -> c.getId()).toList();

            assertThat(myIds).hasSize(DEFAULT_CATEGORY_COUNT);
            assertThat(theirIds).hasSize(DEFAULT_CATEGORY_COUNT);
            assertThat(myIds).doesNotContainAnyElementsOf(theirIds);

            String myFood = findByName(token, "Mercado");
            mockMvc.perform(put(CATEGORIES + "/" + myFood)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("name", "Plaza", "icon", "basket", "color", "#4CAF50"))))
                    .andExpect(status().isOk());

            mockMvc.perform(get(CATEGORIES + "?type=EXPENSE").header("Authorization", "Bearer " + otherToken))
                    .andExpect(jsonPath("$[?(@.name == 'Mercado')]").exists());
        }

        @Test
        @DisplayName("la categoría de Ahorro llega con su systemKey")
        void savingsCategoryHasSystemKey() throws Exception {
            var user = userRepository.findByEmailIgnoringCase("kevin@numi.app").orElseThrow();

            assertThat(categoryRepository.findByUserIdAndSystemKey(user.getId(), "SAVINGS"))
                    .isPresent()
                    .get()
                    .satisfies(c -> assertThat(c.getName()).isEqualTo("Ahorro"));
        }
    }

    @Nested
    @DisplayName("GET /categories")
    class ListCategories {

        @Test
        @DisplayName("sin token -> 401")
        void requiresAuthentication() throws Exception {
            mockMvc.perform(get(CATEGORIES)).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("filtra por tipo")
        void filtersByType() throws Exception {
            mockMvc.perform(get(CATEGORIES + "?type=INCOME").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(DEFAULT_INCOME_COUNT))
                    .andExpect(jsonPath("$[?(@.type != 'INCOME')]").doesNotExist());

            mockMvc.perform(get(CATEGORIES + "?type=EXPENSE").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.length()").value(DEFAULT_EXPENSE_COUNT));
        }

        @Test
        @DisplayName("tipo inválido -> 400, no 500")
        void rejectsUnknownType() throws Exception {
            mockMvc.perform(get(CATEGORIES + "?type=CRIPTO").header("Authorization", "Bearer " + token))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Nested
    @DisplayName("POST /categories")
    class CreateCategory {

        @Test
        @DisplayName("crea y devuelve 201 con Location")
        void createsCategory() throws Exception {
            mockMvc.perform(post(CATEGORIES)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(category("Mascotas", "paw", "#8BC34A", "EXPENSE"))))
                    .andExpect(status().isCreated())
                    .andExpect(header -> assertThat(header.getResponse().getHeader("Location")).contains("/api/v1/categories/"))
                    .andExpect(jsonPath("$.name").value("Mascotas"))
                    .andExpect(jsonPath("$.systemDefault").value(false))
                    .andExpect(jsonPath("$.archivedAt").doesNotExist());
        }

        @Test
        @DisplayName("normaliza el color a mayúsculas")
        void normalizesColorToUppercase() throws Exception {
            mockMvc.perform(post(CATEGORIES)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(category("Mascotas", "paw", "#8bc34a", "EXPENSE"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.color").value("#8BC34A"));
        }

        @Test
        @DisplayName("nombre duplicado del mismo tipo -> 409")
        void rejectsDuplicateNameWithinType() throws Exception {
            mockMvc.perform(post(CATEGORIES)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(category("Mercado", "paw", "#8BC34A", "EXPENSE"))))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("RESOURCE_CONFLICT"));
        }

        @Test
        @DisplayName("el duplicado se detecta ignorando mayúsculas")
        void duplicateCheckIgnoresCase() throws Exception {
            mockMvc.perform(post(CATEGORIES)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(category("MERCADO", "paw", "#8BC34A", "EXPENSE"))))
                    .andExpect(status().isConflict());
        }

        @Test
        @DisplayName("mismo nombre en el OTRO tipo sí se permite")
        void allowsSameNameInDifferentType() throws Exception {
            mockMvc.perform(post(CATEGORIES)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(category("Mercado", "cart", "#4CAF50", "INCOME"))))
                    .andExpect(status().isCreated());
        }

        @Test
        @DisplayName("color que no es hex -> 400")
        void rejectsInvalidColor() throws Exception {
            mockMvc.perform(post(CATEGORIES)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(category("Mascotas", "paw", "verde", "EXPENSE"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("color"));
        }
    }

    @Nested
    @DisplayName("PUT /categories/{id}")
    class UpdateCategory {

        @Test
        @DisplayName("renombra una por defecto: son del usuario")
        void renamesDefaultCategory() throws Exception {
            String id = findByName(token, "Mercado");

            mockMvc.perform(put(CATEGORIES + "/" + id)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("name", "Plaza de mercado", "icon", "basket", "color", "#00FF00"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("Plaza de mercado"))
                    .andExpect(jsonPath("$.color").value("#00FF00"));
        }

        @Test
        @DisplayName("renombrarla con su mismo nombre no choca consigo misma")
        void allowsKeepingOwnName() throws Exception {
            String id = findByName(token, "Mercado");

            mockMvc.perform(put(CATEGORIES + "/" + id)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("name", "Mercado", "icon", "basket", "color", "#00FF00"))))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("mandar 'type' en el cuerpo NO cambia el tipo")
        void ignoresTypeInPayload() throws Exception {
            // el DTO no lleva type y la columna es updatable=false
            String id = findByName(token, "Mercado");

            mockMvc.perform(put(CATEGORIES + "/" + id)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("name", "Mercado", "icon", "basket",
                                    "color", "#00FF00", "type", "INCOME"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.type").value("EXPENSE"));
        }

        @Test
        @DisplayName("renombrar a un nombre ya ocupado -> 409")
        void rejectsRenameToTakenName() throws Exception {
            String id = findByName(token, "Mercado");

            mockMvc.perform(put(CATEGORIES + "/" + id)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("name", "Transporte", "icon", "bus", "color", "#2196F3"))))
                    .andExpect(status().isConflict());
        }
    }

    @Nested
    @DisplayName("DELETE /categories/{id} y restore")
    class ArchiveAndRestore {

        @Test
        @DisplayName("archiva sin borrar: desaparece del listado pero sigue existiendo")
        void archivesWithoutDeleting() throws Exception {
            String id = findByName(token, "Ropa");

            mockMvc.perform(delete(CATEGORIES + "/" + id).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            mockMvc.perform(get(CATEGORIES).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.length()").value(DEFAULT_CATEGORY_COUNT - 1));

            assertThat(categoryRepository.findById(java.util.UUID.fromString(id))).isPresent();

            mockMvc.perform(get(CATEGORIES + "?includeArchived=true").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.length()").value(DEFAULT_CATEGORY_COUNT));
        }

        @Test
        @DisplayName("archivar libera el nombre para reutilizarlo")
        void archivingFreesTheName() throws Exception {
            String id = findByName(token, "Ropa");
            mockMvc.perform(delete(CATEGORIES + "/" + id).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            mockMvc.perform(post(CATEGORIES)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(category("Ropa", "shirt", "#00BCD4", "EXPENSE"))))
                    .andExpect(status().isCreated());
        }

        @Test
        @DisplayName("archivar dos veces es idempotente")
        void archiveIsIdempotent() throws Exception {
            String id = findByName(token, "Ropa");

            mockMvc.perform(delete(CATEGORIES + "/" + id).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());
            mockMvc.perform(delete(CATEGORIES + "/" + id).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());
        }

        @Test
        @DisplayName("restaura y vuelve al listado")
        void restoresCategory() throws Exception {
            String id = findByName(token, "Ropa");
            mockMvc.perform(delete(CATEGORIES + "/" + id).header("Authorization", "Bearer " + token));

            mockMvc.perform(post(CATEGORIES + "/" + id + "/restore").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.archivedAt").doesNotExist());

            mockMvc.perform(get(CATEGORIES).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.length()").value(DEFAULT_CATEGORY_COUNT));
        }

        @Test
        @DisplayName("restaurar cuando otra ya tomó el nombre -> 409, no un 500 del índice")
        void rejectsRestoreWhenNameWasTaken() throws Exception {
            String id = findByName(token, "Ropa");
            mockMvc.perform(delete(CATEGORIES + "/" + id).header("Authorization", "Bearer " + token));

            mockMvc.perform(post(CATEGORIES)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(category("Ropa", "shirt", "#00BCD4", "EXPENSE"))))
                    .andExpect(status().isCreated());

            mockMvc.perform(post(CATEGORIES + "/" + id + "/restore").header("Authorization", "Bearer " + token))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("RESOURCE_CONFLICT"));
        }

        @Test
        @DisplayName("la categoría de Ahorro no se puede archivar")
        void refusesToArchiveSavingsCategory() throws Exception {
            String id = findByName(token, "Ahorro");

            // isUnprocessableContent, no isUnprocessableEntity: deprecado en Spring 7 (RFC 9110)
            mockMvc.perform(delete(CATEGORIES + "/" + id).header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("BUSINESS_RULE_VIOLATION"));
        }

        @Test
        @DisplayName("pero sí se puede renombrar: sigue siendo suya")
        void savingsCategoryCanStillBeRenamed() throws Exception {
            String id = findByName(token, "Ahorro");

            mockMvc.perform(put(CATEGORIES + "/" + id)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("name", "Guardadito", "icon", "piggy-bank", "color", "#009688"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("Guardadito"))
                    .andExpect(jsonPath("$.systemKey").value("SAVINGS"));
        }
    }

    @Nested
    @DisplayName("Aislamiento")
    class Isolation {

        @Test
        @DisplayName("la categoría de otro usuario da 404, no 403")
        void otherUsersCategoryIsNotFound() throws Exception {
            String otherToken = registerAndGetToken("otra@numi.app");
            String theirCategory = findByName(otherToken, "Mercado");

            // 404, no 403: un 403 confirmaría que ese id existe
            mockMvc.perform(get(CATEGORIES + "/" + theirCategory).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        }

        @Test
        @DisplayName("tampoco se puede archivar la de otro")
        void cannotArchiveOtherUsersCategory() throws Exception {
            String otherToken = registerAndGetToken("otra@numi.app");
            String theirCategory = findByName(otherToken, "Ropa");

            mockMvc.perform(delete(CATEGORIES + "/" + theirCategory).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNotFound());

            mockMvc.perform(get(CATEGORIES + "/" + theirCategory).header("Authorization", "Bearer " + otherToken))
                    .andExpect(status().isOk());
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

    private String findByName(String userToken, String name) throws Exception {
        String body = mockMvc.perform(get(CATEGORIES).header("Authorization", "Bearer " + userToken))
                .andReturn().getResponse().getContentAsString();

        for (JsonNode node : objectMapper.readTree(body)) {
            if (name.equals(node.get("name").asString())) {
                return node.get("id").asString();
            }
        }
        throw new AssertionError("No se encontró la categoría '" + name + "'");
    }

    private Map<String, Object> category(String name, String icon, String color, String type) {
        return Map.of("name", name, "icon", icon, "color", color, "type", type);
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }
}
