package com.numi.infrastructure.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param from         remitente completo, ej. {@code "Nubi <no-reply@tudominio.com>"}.
 *                     Resend exige que el dominio esté verificado en la cuenta;
 *                     mientras no lo esté, el único remitente que acepta es
 *                     {@code onboarding@resend.dev}.
 * @param resendApiKey clave de la API de Resend. Solo la usa
 *                     {@link ResendEmailSender}, que ni se crea con otro provider.
 */
@ConfigurationProperties(prefix = "numi.mail")
public record MailProperties(String from, String resendApiKey) {
}
