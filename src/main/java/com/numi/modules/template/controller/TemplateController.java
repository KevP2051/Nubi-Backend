package com.numi.modules.template.controller;

import com.numi.common.security.AuthenticatedUser;
import com.numi.modules.template.dto.ApplyTemplateRequest;
import com.numi.modules.template.dto.ApplyTemplateResponse;
import com.numi.modules.template.dto.CreateTemplateRequest;
import com.numi.modules.template.dto.TemplateItemRequest;
import com.numi.modules.template.dto.TemplateItemResponse;
import com.numi.modules.template.dto.TemplateResponse;
import com.numi.modules.template.mapper.TemplateMapper;
import com.numi.modules.template.service.TemplateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/templates")
@RequiredArgsConstructor
@Tag(name = "Templates", description = "Colecciones de movimientos reutilizables")
public class TemplateController {

        private final TemplateService templateService;
        private final TemplateMapper templateMapper;

        @GetMapping
        @Operation(summary = "Listar plantillas", description = "Sin los ítems: para el detalle, GET /{id}.")
        ResponseEntity<List<TemplateResponse>> list(@AuthenticationPrincipal AuthenticatedUser currentUser) {
                return ResponseEntity.ok(templateService.list(currentUser.id()).stream()
                                .map(templateMapper::toSummaryResponse)
                                .toList());
        }

        @GetMapping("/{id}")
        @Operation(summary = "Consultar una plantilla con sus líneas")
        @ApiResponse(responseCode = "404", description = "No existe, o es de otro usuario", content = @Content)
        ResponseEntity<TemplateResponse> get(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id) {
                return ResponseEntity.ok(templateMapper.toResponse(templateService.get(currentUser.id(), id)));
        }

        @PostMapping
        @Operation(summary = "Crear una plantilla", description = "Una plantilla es una colección: 'Netflix' tiene un ítem, 'Gastos fijos' puede tener cuatro.")
        @ApiResponse(responseCode = "201", description = "Creada")
        @ApiResponse(responseCode = "409", description = "Ya tienes una con ese nombre", content = @Content)
        ResponseEntity<TemplateResponse> create(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @Valid @RequestBody CreateTemplateRequest request) {
                TemplateResponse created = templateMapper.toResponse(templateService.create(currentUser.id(), request));
                return ResponseEntity.created(URI.create("/api/v1/templates/" + created.id())).body(created);
        }

        @PutMapping("/{id}")
        @Operation(summary = "Actualizar una plantilla")
        ResponseEntity<TemplateResponse> update(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id,
                        @Valid @RequestBody CreateTemplateRequest request) {
                return ResponseEntity
                                .ok(templateMapper.toResponse(templateService.update(currentUser.id(), id, request)));
        }

        @DeleteMapping("/{id}")
        @Operation(summary = "Eliminar una plantilla", description = "Los movimientos ya creados desde ella se conservan: fueron gastos reales.")
        @ApiResponse(responseCode = "204", description = "Eliminada")
        ResponseEntity<Void> delete(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id) {
                templateService.delete(currentUser.id(), id);
                return ResponseEntity.noContent().build();
        }

        @PostMapping("/{id}/items")
        @Operation(summary = "Añadir una línea", description = "Deja `amount` en null si el importe varía cada mes: se pedirá al aplicar la plantilla.")
        @ApiResponse(responseCode = "201", description = "Añadida")
        ResponseEntity<TemplateItemResponse> addItem(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id,
                        @Valid @RequestBody TemplateItemRequest request) {
                return ResponseEntity.status(HttpStatus.CREATED).body(
                                templateMapper.toItemResponse(templateService.addItem(currentUser.id(), id, request)));
        }

        @PutMapping("/{id}/items/{itemId}")
        @Operation(summary = "Actualizar una línea")
        ResponseEntity<TemplateItemResponse> updateItem(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id,
                        @PathVariable UUID itemId,
                        @Valid @RequestBody TemplateItemRequest request) {
                return ResponseEntity.ok(templateMapper.toItemResponse(
                                templateService.updateItem(currentUser.id(), id, itemId, request)));
        }

        @DeleteMapping("/{id}/items/{itemId}")
        @Operation(summary = "Quitar una línea")
        @ApiResponse(responseCode = "204", description = "Eliminada")
        ResponseEntity<Void> removeItem(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id,
                        @PathVariable UUID itemId) {
                templateService.removeItem(currentUser.id(), id, itemId);
                return ResponseEntity.noContent().build();
        }

        @PostMapping("/{id}/apply")
        @Operation(summary = "Aplicar la plantilla a un mes", description = """
                        **`dryRun: true` no escribe nada** y devuelve exactamente lo que se
                        crearía. Es lo que permite mostrar "vas a crear estos 4 movimientos"
                        antes de tocar el balance.

                        `target`:
                        * `TRANSACTIONS` — crea movimientos reales.
                        * `MONTHLY_PLAN` — rellena la planificación del mes (que debe existir).

                        Los ítems sin importe fijo necesitan uno en `amounts` (indexado por id
                        de ítem); si falta, ese ítem se **omite** y aparece en `skipped` con el
                        motivo, en vez de abortar toda la operación.

                        Los días se recortan al mes destino: un ítem del día 31 aplicado a
                        abril cae el 30.
                        """)
        @ApiResponse(responseCode = "200", description = "Aplicada, o simulada si dryRun")
        @ApiResponse(responseCode = "404", description = "No hay planificación para ese mes (con target=MONTHLY_PLAN)", content = @Content)
        @ApiResponse(responseCode = "422", description = "La plantilla no tiene líneas", content = @Content)
        ResponseEntity<ApplyTemplateResponse> apply(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id,
                        @Valid @RequestBody ApplyTemplateRequest request) {
                return ResponseEntity.ok(templateService.apply(currentUser.id(), id, request));
        }
}
