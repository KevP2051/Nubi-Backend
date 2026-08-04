package com.numi.modules.user.controller;

import com.numi.common.security.AuthenticatedUser;
import com.numi.modules.user.dto.UpdatePreferencesRequest;
import com.numi.modules.user.dto.UpdateUserRequest;
import com.numi.modules.user.dto.UserPreferencesResponse;
import com.numi.modules.user.dto.UserResponse;
import com.numi.modules.user.mapper.UserMapper;
import com.numi.modules.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@Tag(name = "Users", description = "Perfil y configuración del usuario")
public class UserController {

    private final UserService userService;
    private final UserMapper userMapper;

    @GetMapping("/me")
    @Operation(summary = "Consultar el perfil")
    @ApiResponse(responseCode = "200", description = "Perfil del usuario autenticado")
    @ApiResponse(responseCode = "401", description = "Falta el token o no es válido", content = @Content)
    ResponseEntity<UserResponse> getProfile(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return ResponseEntity.ok(userMapper.toResponse(userService.getProfile(currentUser.id())));
    }

    @PatchMapping("/me")
    @Operation(summary = "Actualizar el perfil", description = """
            Solo el nombre.

            El email no se cambia aquí: es la identidad de login y el canal de
            recuperación, así que un cambio sin verificar la dirección nueva
            convertiría un typo en una pérdida de cuenta irreversible.
            Para la contraseña, `POST /api/v1/auth/change-password`.
            """)
    @ApiResponse(responseCode = "200", description = "Perfil actualizado")
    @ApiResponse(responseCode = "400", description = "Datos inválidos", content = @Content)
    ResponseEntity<UserResponse> updateProfile(@AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody UpdateUserRequest request) {
        return ResponseEntity.ok(
                userMapper.toResponse(userService.updateFullName(currentUser.id(), request.fullName())));
    }

    @GetMapping("/me/preferences")
    @Operation(summary = "Consultar la configuración")
    @ApiResponse(responseCode = "200", description = "Configuración actual")
    ResponseEntity<UserPreferencesResponse> getPreferences(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return ResponseEntity.ok(userMapper.toResponse(userService.getPreferences(currentUser.id())));
    }

    @PutMapping("/me/preferences")
    @Operation(summary = "Reemplazar la configuración", description = """
            PUT, no PATCH: hay que enviar los seis campos. Los omitidos no se
            conservan, se rechazan como inválidos.

            `timezone` y `monthStartDay` no son cosméticos: definen qué significa
            "hoy", "esta semana" y "este mes" en dashboard y reports.
            """)
    @ApiResponse(responseCode = "200", description = "Configuración actualizada")
    @ApiResponse(responseCode = "400", description = "Zona horaria, divisa u otro campo inválido", content = @Content)
    ResponseEntity<UserPreferencesResponse> updatePreferences(@AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody UpdatePreferencesRequest request) {
        return ResponseEntity.ok(
                userMapper.toResponse(userService.updatePreferences(currentUser.id(), request)));
    }
}
