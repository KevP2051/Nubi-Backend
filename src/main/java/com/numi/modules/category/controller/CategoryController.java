package com.numi.modules.category.controller;

import com.numi.common.enums.TransactionType;
import com.numi.common.security.AuthenticatedUser;
import com.numi.modules.category.dto.CategoryResponse;
import com.numi.modules.category.dto.CreateCategoryRequest;
import com.numi.modules.category.dto.UpdateCategoryRequest;
import com.numi.modules.category.mapper.CategoryMapper;
import com.numi.modules.category.service.CategoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/categories")
@RequiredArgsConstructor
@Tag(name = "Categories", description = "Categorías de ingreso y gasto")
public class CategoryController {

    private final CategoryService categoryService;
    private final CategoryMapper categoryMapper;

    @GetMapping
    @Operation(summary = "Listar categorías",
            description = "Ordenadas por tipo y orden de presentación. Las archivadas se excluyen salvo que se pidan.")
    ResponseEntity<List<CategoryResponse>> list(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Parameter(description = "Filtra por tipo. Sin valor, devuelve ambos.")
            @RequestParam(required = false) TransactionType type,
            @Parameter(description = "Incluir las archivadas")
            @RequestParam(defaultValue = "false") boolean includeArchived) {

        return ResponseEntity.ok(categoryMapper.toResponseList(
                categoryService.list(currentUser.id(), type, includeArchived)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consultar una categoría")
    @ApiResponse(responseCode = "200", description = "La categoría")
    @ApiResponse(responseCode = "404", description = "No existe, o es de otro usuario", content = @Content)
    ResponseEntity<CategoryResponse> get(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                         @PathVariable UUID id) {
        return ResponseEntity.ok(categoryMapper.toResponse(categoryService.get(currentUser.id(), id)));
    }

    @PostMapping
    @Operation(summary = "Crear una categoría")
    @ApiResponse(responseCode = "201", description = "Creada")
    @ApiResponse(responseCode = "409", description = "Ya existe una con ese nombre y tipo", content = @Content)
    ResponseEntity<CategoryResponse> create(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                            @Valid @RequestBody CreateCategoryRequest request) {
        CategoryResponse created = categoryMapper.toResponse(
                categoryService.create(currentUser.id(), request));

        return ResponseEntity.created(URI.create("/api/v1/categories/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Actualizar una categoría",
            description = "Nombre, icono y color. El tipo no se puede cambiar.")
    @ApiResponse(responseCode = "409", description = "Ya existe otra con ese nombre y tipo", content = @Content)
    ResponseEntity<CategoryResponse> update(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                            @PathVariable UUID id,
                                            @Valid @RequestBody UpdateCategoryRequest request) {
        return ResponseEntity.ok(categoryMapper.toResponse(
                categoryService.update(currentUser.id(), id, request)));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Archivar una categoría",
            description = "Archiva, no borra. Reversible con POST /{id}/restore.")
    @ApiResponse(responseCode = "204", description = "Archivada")
    @ApiResponse(responseCode = "422", description = "Es la categoría de Ahorro", content = @Content)
    ResponseEntity<Void> archive(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                 @PathVariable UUID id) {
        categoryService.archive(currentUser.id(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/restore")
    @Operation(summary = "Restaurar una categoría archivada")
    @ApiResponse(responseCode = "200", description = "Restaurada")
    @ApiResponse(responseCode = "409", description = "Otra categoría activa ocupa ya ese nombre", content = @Content)
    ResponseEntity<CategoryResponse> restore(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                             @PathVariable UUID id) {
        return ResponseEntity.ok(categoryMapper.toResponse(categoryService.restore(currentUser.id(), id)));
    }
}
