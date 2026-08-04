package com.numi.modules.auth.controller;

import com.numi.common.security.AuthenticatedUser;
import com.numi.modules.auth.dto.AuthResponse;
import com.numi.modules.auth.dto.ChangePasswordRequest;
import com.numi.modules.auth.dto.ForgotPasswordRequest;
import com.numi.modules.auth.dto.LoginRequest;
import com.numi.modules.auth.dto.MessageResponse;
import com.numi.modules.auth.dto.RefreshRequest;
import com.numi.modules.auth.dto.RegisterRequest;
import com.numi.modules.auth.dto.ResetPasswordRequest;
import com.numi.modules.auth.service.AuthService;
import com.numi.modules.auth.service.PasswordResetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Registro, sesión y gestión de contraseñas")
public class AuthController {

    private final AuthService authService;
    private final PasswordResetService passwordResetService;

    @PostMapping("/register")
    @SecurityRequirements   
    @Operation(summary = "Crear una cuenta",
            description = "Registra al usuario, crea sus preferencias por defecto y devuelve los tokens.")
    @ApiResponse(responseCode = "201", description = "Cuenta creada")
    @ApiResponse(responseCode = "409", description = "El email ya está registrado", content = @io.swagger.v3.oas.annotations.media.Content)
    @ApiResponse(responseCode = "400", description = "Datos inválidos", content = @io.swagger.v3.oas.annotations.media.Content)
    ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request,
                                          HttpServletRequest httpRequest) {
        AuthResponse response = authService.register(request, httpRequest.getHeader("User-Agent"));
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/login")
    @SecurityRequirements
    @Operation(summary = "Iniciar sesión")
    @ApiResponse(responseCode = "200", description = "Autenticado")
    @ApiResponse(responseCode = "401", description = "Email o contraseña incorrectos", content = @io.swagger.v3.oas.annotations.media.Content)
    ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request,
                                       HttpServletRequest httpRequest) {
        return ResponseEntity.ok(authService.login(request, httpRequest.getHeader("User-Agent")));
    }

    @PostMapping("/refresh")
    @SecurityRequirements
    @Operation(summary = "Renovar el access token",
            description = """
                    Consume el refresh token y devuelve un par nuevo. El token enviado
                    queda invalidado: guarda siempre el que devuelve esta llamada.

                    Reenviar un refresh ya consumido revoca **todas** las sesiones del
                    usuario: significa que existen dos copias del token y no hay forma
                    de saber cuál es la legítima.
                    """)
    @ApiResponse(responseCode = "200", description = "Par de tokens renovado")
    @ApiResponse(responseCode = "401", description = "Token inválido, caducado o ya usado", content = @io.swagger.v3.oas.annotations.media.Content)
    ResponseEntity<AuthResponse> refresh(@Valid @RequestBody RefreshRequest request,
                                         HttpServletRequest httpRequest) {
        return ResponseEntity.ok(authService.refresh(request.refreshToken(), httpRequest.getHeader("User-Agent")));
    }

    @PostMapping("/logout")
    @Operation(summary = "Cerrar sesión",
            description = "Revoca el refresh token indicado. El access token sigue siendo válido hasta que caduque (máx. 15 min): es el precio de no consultar la BD en cada petición.")
    @ApiResponse(responseCode = "204", description = "Sesión cerrada")
    ResponseEntity<Void> logout(@Valid @RequestBody RefreshRequest request) {
        authService.logout(request.refreshToken());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/change-password")
    @Operation(summary = "Cambiar la contraseña",
            description = """
                    Exige la contraseña actual. Al cambiarla se cierran todas las demás
                    sesiones del usuario.

                    Devuelve un **par de tokens nuevo** para este dispositivo: los
                    anteriores quedan revocados junto con los del resto, así que hay que
                    guardar los que devuelve esta llamada o la sesión morirá en la
                    siguiente rotación.
                    """)
    @ApiResponse(responseCode = "200", description = "Contraseña cambiada; sesión renovada")
    @ApiResponse(responseCode = "401", description = "La contraseña actual no es correcta", content = @io.swagger.v3.oas.annotations.media.Content)
    ResponseEntity<AuthResponse> changePassword(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                @Valid @RequestBody ChangePasswordRequest request,
                                                HttpServletRequest httpRequest) {
        return ResponseEntity.ok(authService.changePassword(
                currentUser.id(), request, httpRequest.getHeader("User-Agent")));
    }

    @PostMapping("/forgot-password")
    @SecurityRequirements
    @Operation(summary = "Pedir un código de recuperación",
            description = """
                    Responde **200 siempre**, exista o no el email.

                    No es un descuido: un 404 para emails desconocidos permitiría
                    averiguar qué cuentas existen probando direcciones.
                    """)
    @ApiResponse(responseCode = "200", description = "Si el email existe, se ha enviado el código")
    ResponseEntity<MessageResponse> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        passwordResetService.requestReset(request.email());
        return ResponseEntity.ok(new MessageResponse(
                "Si el email está registrado, recibirás un código para restablecer tu contraseña."));
    }

    @PostMapping("/reset-password")
    @SecurityRequirements
    @Operation(summary = "Restablecer la contraseña con el código del email",
            description = """
                    Código de 6 dígitos, un solo uso, 10 minutos de vida y **5 intentos**.
                    Al restablecer se cierran todas las sesiones.

                    Hace falta mandar también el email con el que se pidió: es lo que
                    acota la búsqueda a una cuenta. Sin él, probar códigos al azar
                    sería una tirada contra todos los resets pendientes a la vez.

                    El 401 no distingue entre email desconocido, código equivocado,
                    caducado o con los intentos agotados: separarlos revelaría qué
                    cuentas existen y cuáles tienen un reset en curso.
                    """)
    @ApiResponse(responseCode = "204", description = "Contraseña restablecida")
    @ApiResponse(responseCode = "401", description = "Código inválido, caducado, ya usado o sin intentos", content = @io.swagger.v3.oas.annotations.media.Content)
    ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwordResetService.resetPassword(request.email(), request.code(), request.newPassword());
        return ResponseEntity.noContent().build();
    }
}
