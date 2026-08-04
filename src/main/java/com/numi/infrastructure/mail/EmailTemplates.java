package com.numi.infrastructure.mail;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;


@Component
public class EmailTemplates {

    
    private static final Map<String, Map<String, String>> TEMPLATE_IMAGES = Map.of(
            "welcome", Map.of("logo", "logo.png", "mascot", "hello.png"),
            "password-reset", Map.of("logo", "logo.png", "mascot", "thinking.png"));

   
    private final Map<String, String> htmlCache = new ConcurrentHashMap<>();
    private final Map<String, byte[]> imageCache = new ConcurrentHashMap<>();

    /**
     * @param name      nombre del fichero sin extensión, ej. {@code "welcome"}
     * @param variables valores para los {@code {{marcadores}}}. Se escapan como
     *                  HTML: el nombre del usuario es texto que él escribió, y sin
     *                  escapar un {@code <} suyo rompería la maqueta en el mejor
     *                  caso e inyectaría marcado en el peor.
     */
    public RenderedEmail render(String name, Map<String, String> variables) {
        String html = htmlCache.computeIfAbsent(name, EmailTemplates::loadHtml);

        for (Map.Entry<String, String> variable : variables.entrySet()) {
            html = html.replace("{{" + variable.getKey() + "}}", escape(variable.getValue()));
        }
       
        html = html.replace("{{year}}", String.valueOf(Year.now().getValue()));

        List<InlineImage> images = TEMPLATE_IMAGES.getOrDefault(name, Map.of())
                .entrySet().stream()
                .map(entry -> new InlineImage(
                        entry.getKey(),
                        entry.getValue(),
                        imageCache.computeIfAbsent(entry.getValue(), EmailTemplates::loadImage)))
                .toList();

        return new RenderedEmail(html, images);
    }

    public record RenderedEmail(String html, List<InlineImage> images) {
    }

    /**
     * Imagen incrustada en el propio correo.
     * <p>
     * Adjunto en línea y no una URL porque no hay dónde alojarla: la app todavía no
     * tiene sitio público. La contrapartida es peso —el correo carga ~150 KB de
     * PNG— y que Gmail las esconde hasta que el usuario acepta. De ahí que nada
     * importante viva dentro de una imagen: el código va en texto.
     *
     * @param contentId lo que la plantilla referencia como {@code src="cid:logo"}
     */
    public record InlineImage(String contentId, String fileName, byte[] bytes) {

        /** Todas las imágenes de correo son PNG; el día que no, esto se entera. */
        public String contentType() {
            return "image/png";
        }
    }

    private static String loadHtml(String name) {
        return new String(load("email/" + name + ".html"), StandardCharsets.UTF_8);
    }

    private static byte[] loadImage(String fileName) {
        return load("email/assets/" + fileName);
    }

    private static byte[] load(String path) {
        try (var in = new ClassPathResource(path).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Falta el recurso de correo " + path, e);
        }
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
