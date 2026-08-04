package com.numi.infrastructure.mail;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Implementación por defecto: escribe el enlace en el log en vez de enviarlo.
 * <p>
 * Permite probar el flujo completo de recuperación sin servidor SMTP. Cuando
 * exista un SmtpEmailSender, bastará con {@code numi.mail.provider=smtp} para
 * cambiarlo sin tocar el servicio que lo usa.
 * <p>
 * <b>No apto para producción</b>: cualquiera con acceso a los logs podría
 * cambiar la contraseña de cualquier cuenta. De ahí el aviso al arrancar.
 */
@Component
@ConditionalOnProperty(prefix = "numi.mail", name = "provider", havingValue = "log", matchIfMissing = true)
@Slf4j
public class LoggingEmailSender implements EmailSender {

    public LoggingEmailSender() {
        log.warn("EmailSender = LOG. Los códigos de recuperación se escriben en el log y NO se envían. " +
                "No usar en producción: expone el token a cualquiera que lea los logs.");
    }

    @Override
    public void sendPasswordResetEmail(String toEmail, String fullName, String resetToken, Duration validFor) {
        log.info("""

                        ┌─────────────────────────────────────────────────────────
                        │ EMAIL SIMULADO — recuperación de contraseña
                        │ Para   : {} <{}>
                        │ Vigencia: {} minutos
                        │ Token  : {}
                        └─────────────────────────────────────────────────────────""",
                fullName, toEmail, validFor.toMinutes(), resetToken);
    }

    @Override
    public void sendWelcomeEmail(String toEmail, String fullName) {
        log.info("EMAIL SIMULADO — bienvenida para {} <{}>", fullName, toEmail);
    }
}
