package com.numi.modules.notification.controller;

import com.numi.common.dto.PageResponse;
import com.numi.common.security.AuthenticatedUser;
import com.numi.modules.notification.dto.NotificationPreferenceResponse;
import com.numi.modules.notification.dto.NotificationResponse;
import com.numi.modules.notification.dto.UnreadCountResponse;
import com.numi.modules.notification.dto.UpdatePreferencesRequest;
import com.numi.modules.notification.mapper.NotificationMapper;
import com.numi.modules.notification.entity.NotificationPreference;
import com.numi.modules.notification.entity.NotificationType;
import com.numi.modules.notification.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
@Tag(name = "Notifications", description = "Avisos y recordatorios")
public class NotificationController {

    private final NotificationService notificationService;
    private final NotificationMapper notificationMapper;

    @GetMapping
    @Operation(summary = "Listar notificaciones", description = "Las más recientes primero.")
    ResponseEntity<PageResponse<NotificationResponse>> list(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Parameter(description = "true solo leídas, false solo sin leer, ausente todas")
            @RequestParam(required = false) Boolean read,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {

        return ResponseEntity.ok(PageResponse.from(
                notificationService.list(currentUser.id(), read, pageable),
                notificationMapper::toResponse));
    }

    @GetMapping("/unread-count")
    @Operation(summary = "Cuántas sin leer", description = "Lo que muestra el icono de la campana.")
    ResponseEntity<UnreadCountResponse> unreadCount(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return ResponseEntity.ok(new UnreadCountResponse(notificationService.countUnread(currentUser.id())));
    }

    @PatchMapping("/{id}/read")
    @Operation(summary = "Marcar como leída")
    @ApiResponse(responseCode = "404", description = "No existe, o es de otro usuario", content = @Content)
    ResponseEntity<NotificationResponse> markRead(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                  @PathVariable UUID id) {
        return ResponseEntity.ok(notificationMapper.toResponse(notificationService.markRead(currentUser.id(), id)));
    }

    @PostMapping("/read-all")
    @Operation(summary = "Marcar todas como leídas")
    ResponseEntity<UnreadCountResponse> markAllRead(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        notificationService.markAllRead(currentUser.id());
        return ResponseEntity.ok(new UnreadCountResponse(0));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Eliminar una notificación", description = "Borrado permanente.")
    @ApiResponse(responseCode = "204", description = "Eliminada")
    ResponseEntity<Void> delete(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                @PathVariable UUID id) {
        notificationService.delete(currentUser.id(), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/preferences")
    @Operation(summary = "Consultar preferencias", description = "Devuelve todos los tipos, activados por defecto.")
    ResponseEntity<List<NotificationPreferenceResponse>> preferences(
            @AuthenticationPrincipal AuthenticatedUser currentUser) {

        Map<NotificationType, Boolean> stored = notificationService.preferences(currentUser.id()).stream()
                .collect(Collectors.toMap(NotificationPreference::getType, NotificationPreference::isEnabled));

        return ResponseEntity.ok(Arrays.stream(NotificationType.values())
                .map(type -> new NotificationPreferenceResponse(
                        type, type.label(), stored.getOrDefault(type, true)))
                .toList());
    }

    @PutMapping("/preferences")
    @Operation(summary = "Actualizar preferencias",
            description = "Solo se tocan los tipos incluidos en el cuerpo; el resto se queda como estaba.")
    ResponseEntity<List<NotificationPreferenceResponse>> updatePreferences(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody UpdatePreferencesRequest request) {

        request.preferences().forEach((type, enabled) ->
                notificationService.updatePreference(currentUser.id(), type, enabled));

        return preferences(currentUser);
    }

}
