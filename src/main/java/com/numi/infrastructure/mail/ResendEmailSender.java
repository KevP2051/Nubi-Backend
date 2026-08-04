package com.numi.infrastructure.mail;

import com.numi.infrastructure.mail.EmailTemplates.InlineImage;
import com.numi.infrastructure.mail.EmailTemplates.RenderedEmail;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;


@Component
@ConditionalOnProperty(prefix = "numi.mail", name = "provider", havingValue = "resend")
@Slf4j
public class ResendEmailSender implements EmailSender {

    private static final String API_URL = "https://api.resend.com";

    private final RestClient restClient;
    private final EmailTemplates templates;
    private final String from;

    public ResendEmailSender(MailProperties properties, EmailTemplates templates,
                             RestClient.Builder restClientBuilder) {
        // Sin clave el bean no puede funcionar, y descubrirlo en el primer registro
        // significa descubrirlo en producción. Mejor no arrancar.
        if (!StringUtils.hasText(properties.resendApiKey())) {
            throw new IllegalStateException(
                    "numi.mail.provider=resend pero falta RESEND_API_KEY");
        }

        this.restClient = restClientBuilder
                .baseUrl(API_URL)
                .defaultHeader("Authorization", "Bearer " + properties.resendApiKey())
                .build();
        this.templates = templates;
        this.from = properties.from();
    }

    @Override
    public void sendPasswordResetEmail(String toEmail, String fullName, String resetToken, Duration validFor) {
        send(toEmail,
                "Tu código para recuperar la contraseña",
                templates.render("password-reset", Map.of(
                        "fullName", firstName(fullName),
                        "code", resetToken,
                        "minutes", String.valueOf(validFor.toMinutes()))));

        // El token nunca al log: el sentido de mandarlo por correo es que solo
        // exista en el buzón del usuario.
        log.info("Email de recuperación enviado a {}", toEmail);
    }

    @Override
    public void sendWelcomeEmail(String toEmail, String fullName) {
        send(toEmail,
                "Bienvenido a Nubi",
                templates.render("welcome", Map.of("fullName", firstName(fullName))));

        log.info("Email de bienvenida enviado a {}", toEmail);
    }

    private void send(String toEmail, String subject, RenderedEmail email) {
        List<ResendAttachment> attachments = email.images().stream()
                .map(ResendAttachment::from)
                .toList();

        try {
            restClient.post()
                    .uri("/emails")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ResendRequest(from, List.of(toEmail), subject, email.html(), attachments))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            // El mensaje de Resend explica el motivo real (dominio sin verificar,
            // clave revocada, cuota, destinatario no permitido). Perderlo deja un
            // fallo imposible de diagnosticar sin entrar al panel.
            throw new EmailDeliveryException(
                    "Resend rechazó el envío a " + toEmail + ": " + e.getMessage(), e);
        }
    }

    /**
     * Solo el nombre de pila. "Hola, María Fernanda Restrepo" suena a carta del
     * banco; "Hola, María" suena a la app que la usuaria acaba de instalar.
     */
    private static String firstName(String fullName) {
        if (!StringUtils.hasText(fullName)) {
            return "";
        }
        return fullName.trim().split("\\s+")[0];
    }

    /** Cuerpo de {@code POST /emails}. Jackson lo serializa con estos nombres tal cual. */
    private record ResendRequest(String from, List<String> to, String subject, String html,
                                 List<ResendAttachment> attachments) {
    }

    /**
     * Adjunto en línea. Con {@code content_id} Resend lo marca como inline y la
     * plantilla lo alcanza con {@code src="cid:logo"}; sin él aparecería como un
     * fichero descargable al pie del correo.
     */
    private record ResendAttachment(String filename, String content, String content_type, String content_id) {

        static ResendAttachment from(InlineImage image) {
            return new ResendAttachment(
                    image.fileName(),
                    Base64.getEncoder().encodeToString(image.bytes()),
                    image.contentType(),
                    image.contentId());
        }
    }
}
