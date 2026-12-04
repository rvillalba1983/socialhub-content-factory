package com.socialhub.publishing.adapter.out.http;

import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lo que comparten los clientes de las APIs de publicación (Instagram, inicio de sesión de Meta y Publora): enviar una
 * petición con el {@link HttpClient} de Java y leer la respuesta como JSON. Qué significa cada código y qué se le dice a
 * Raúl lo decide cada cliente.
 */
public final class ApiHttp {

    /** Tiempo máximo para conectar y para una llamada normal (las subidas de archivos ponen el suyo). */
    public static final Duration TIMEOUT = Duration.ofSeconds(30);

    /** Lo que lanza cada cliente cuando no llega respuesta: porque la petición falla o porque se interrumpe la espera. */
    public record NoReply(Function<IOException, RuntimeException> failed, Supplier<RuntimeException> interrupted) {}

    /** El código y el cuerpo de la respuesta; un cuerpo vacío o que no es JSON se lee como un objeto vacío. */
    public record Reply(int status, JsonNode body) {
        public boolean ok() { return status / 100 == 2; }
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HttpClient http;

    public ApiHttp(HttpClient.Redirect redirects) {
        this.http = HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(redirects).build();
    }

    public Reply send(HttpRequest request, NoReply noReply) {
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            return new Reply(response.statusCode(), parse(response.body()));
        } catch (IOException e) {
            throw noReply.failed().apply(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw noReply.interrupted().get();
        }
    }

    /** El texto de un campo; {@code null} si falta, es nulo o está en blanco. */
    public static @Nullable String text(JsonNode node) {
        String s = node.asString("");
        return s.isBlank() ? null : s;
    }

    /** El cuerpo JSON de una petición. */
    public static HttpRequest.BodyPublisher json(Object value) {
        return HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(value));
    }

    /** Los campos como {@code application/x-www-form-urlencoded}, en el orden del mapa. */
    public static String form(Map<String, String> fields) {
        return fields.entrySet().stream().map(e -> encode(e.getKey()) + "=" + encode(e.getValue())).collect(Collectors.joining("&"));
    }

    public static String encode(String part) { return URLEncoder.encode(part, StandardCharsets.UTF_8); }

    public static String withoutTrailingSlash(String url) { return url.endsWith("/") ? url.substring(0, url.length() - 1) : url; }

    private static JsonNode parse(String body) {
        if (body.isBlank()) return JSON.createObjectNode();
        try {
            return JSON.readTree(body);
        } catch (JacksonException e) {
            return JSON.createObjectNode();
        }
    }
}
