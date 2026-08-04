package com.numi.infrastructure.mail;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ResendEmailSender solo se crea con provider=resend, así que nada fuera de
 * producción lo instanciaba: la app llegó a desplegarse sin el módulo que
 * publica RestClient.Builder y reventó al arrancar. Este slice lo levanta sin
 * base de datos ni red.
 */
class ResendEmailSenderWiringTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RestClientAutoConfiguration.class))
            .withBean(EmailTemplates.class)
            .withBean(MailProperties.class, () -> new MailProperties("Nubi <x@y.z>", "re_clave"))
            .withUserConfiguration(ResendEmailSender.class);

    @Test
    @DisplayName("con provider=resend el sender arranca: RestClient.Builder está en el contexto")
    void resendSenderStartsWithAutoConfiguredBuilder() {
        runner.withPropertyValues("numi.mail.provider=resend")
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .hasSingleBean(ResendEmailSender.class));
    }

    @Test
    @DisplayName("sin RESEND_API_KEY no arranca en vez de fallar en el primer envío")
    void missingApiKeyFailsFast() {
        runner.withPropertyValues("numi.mail.provider=resend")
                .withBean(MailProperties.class, () -> new MailProperties("Nubi <x@y.z>", ""))
                .run(context -> assertThat(context).hasFailed());
    }
}
