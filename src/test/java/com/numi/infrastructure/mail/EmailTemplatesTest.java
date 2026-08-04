package com.numi.infrastructure.mail;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class EmailTemplatesTest {

    private final EmailTemplates templates = new EmailTemplates();

    @Test
    void rellenaLaPlantillaDeRecuperacionYNoDejaMarcadoresSueltos() {
        String html = templates.render("password-reset", Map.of(
                "fullName", "Kevin",
                "code", "abc123",
                "minutes", "15")).html();

        assertThat(html).contains("abc123", "15 minutos", "Hola Kevin");
        assertThat(html).doesNotContain("{{");
    }

    @Test
    void rellenaLaPlantillaDeBienvenidaYNoDejaMarcadoresSueltos() {
        String html = templates.render("welcome", Map.of("fullName", "Kevin")).html();

        assertThat(html).contains("Hola, Kevin");
        assertThat(html).doesNotContain("{{");
    }

    @Test
    void escapaElHtmlQueVengaEnElNombre() {
        String html = templates.render("welcome", Map.of("fullName", "<script>alert(1)</script>")).html();

        assertThat(html).doesNotContain("<script>");
        assertThat(html).contains("&lt;script&gt;");
    }

    @Test
    void trueLasImagenesEnLineaDeCadaPlantilla() {
        var welcome = templates.render("welcome", Map.of("fullName", "Kevin"));
        assertThat(welcome.images()).extracting(EmailTemplates.InlineImage::contentId)
                .containsExactlyInAnyOrder("logo", "mascot");
        assertThat(welcome.images()).allSatisfy(image -> assertThat(image.bytes()).isNotEmpty());

        var reset = templates.render("password-reset", Map.of(
                "fullName", "Kevin", "code", "abc123", "minutes", "15"));
        assertThat(reset.images()).extracting(EmailTemplates.InlineImage::contentId)
                .containsExactlyInAnyOrder("logo", "mascot");
    }
}
