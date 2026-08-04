package com.numi.infrastructure.mail;

import com.numi.infrastructure.mail.EmailTemplates.InlineImage;
import com.numi.infrastructure.mail.EmailTemplates.RenderedEmail;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;


@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "numi.mail", name = "provider", havingValue = "smtp")
@Slf4j
public class SmtpEmailSender implements EmailSender {

    private final JavaMailSender mailSender;
    private final MailProperties properties;
    private final EmailTemplates templates;

    @Override
    public void sendPasswordResetEmail(String toEmail, String fullName, String resetToken, Duration validFor) {
        send(toEmail,
                "Tu código para recuperar la contraseña",
                templates.render("password-reset", Map.of(
                        "fullName", firstName(fullName),
                        "code", resetToken,
                        "minutes", String.valueOf(validFor.toMinutes()))));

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
        try {
            MimeMessage message = mailSender.createMimeMessage();
            // multipart=true: hace falta para poder incrustar las imágenes.
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(properties.from());
            helper.setTo(toEmail);
            helper.setSubject(subject);
            helper.setText(email.html(), true);

            for (InlineImage image : email.images()) {
                helper.addInline(image.contentId(),
                        new ByteArrayResource(image.bytes()),
                        image.contentType());
            }

            mailSender.send(message);
        } catch (MessagingException | MailException e) {
            throw new EmailDeliveryException("SMTP rechazó el envío a " + toEmail + ": " + e.getMessage(), e);
        }
    }

    private static String firstName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "";
        }
        return fullName.trim().split("\\s+")[0];
    }
}
