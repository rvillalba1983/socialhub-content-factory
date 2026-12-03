package com.socialhub.publishing.adapter.out.instagram;

import com.socialhub.platform.observability.ExternalCalls;
import com.socialhub.publishing.domain.InstagramAccountInfo;
import com.socialhub.publishing.domain.InstagramAudio;
import com.socialhub.publishing.domain.InstagramContainer;
import com.socialhub.publishing.domain.InstagramContainerState;
import com.socialhub.publishing.domain.InstagramException;
import com.socialhub.publishing.domain.InstagramGateway;
import com.socialhub.publishing.domain.InstagramIdentity;
import com.socialhub.publishing.domain.InstagramMediaInsights;
import com.socialhub.publishing.domain.InstagramQuota;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cliente de la Meta Graph API (inicio de sesión unificado) con el {@link HttpClient} de Java, sin librerías nuevas.
 * Versión fija y configurable. La clave va en la cabecera {@code Authorization} (nunca en la URL) y no se escribe en
 * los registros. Cada llamada queda en «Operaciones externas» con el sistema «Instagram».
 */
@Component
class HttpInstagramGateway implements InstagramGateway {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(HttpInstagramGateway.class);
    static final String SYSTEM = "Instagram";
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final Duration UPLOAD_TIMEOUT = Duration.ofMinutes(15);

    private final String graphUrl;
    private final String uploadUrl;
    private final String version;
    private final ExternalCalls calls;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    private final JsonMapper json = JsonMapper.builder().build();

    HttpInstagramGateway(@Value("${socialhub.instagram.graph-url:https://graph.facebook.com}") String graphUrl,
                         @Value("${socialhub.instagram.upload-url:https://rupload.facebook.com}") String uploadUrl,
                         @Value("${socialhub.instagram.version:v23.0}") String version, ExternalCalls calls) {
        this.graphUrl = trim(graphUrl);
        this.uploadUrl = trim(uploadUrl);
        this.version = version;
        this.calls = calls;
    }

    @Override
    public InstagramIdentity me(String key) {
        JsonNode body = calls.call(SYSTEM, "me", null, () -> get(key, "/me", "id,name"));
        return new InstagramIdentity(body.path("id").asString(""), text(body.path("name")));
    }

    @Override
    public InstagramAccountInfo account(String key, String igUserId) {
        JsonNode body = calls.call(SYSTEM, "account", igUserId, () -> get(key, "/" + enc(igUserId), "id,username"));
        String username = text(body.path("username"));
        if (username == null) {
            throw new InstagramException(InstagramException.Kind.REJECTED, "Meta no devolvió el @usuario de la cuenta " + igUserId);
        }
        return new InstagramAccountInfo(body.path("id").asString(igUserId), username);
    }

    @Override
    public InstagramQuota publishingLimit(String key, String igUserId) {
        JsonNode body = calls.call(SYSTEM, "content_publishing_limit", igUserId,
                () -> get(key, "/" + enc(igUserId) + "/content_publishing_limit", "quota_usage,config"));
        JsonNode first = body.path("data").path(0);
        int used = first.path("quota_usage").asInt(0);
        int total = first.path("config").path("quota_total").asInt(100);
        return new InstagramQuota(used, total);
    }

    @Override
    public String createContainer(String key, String igUserId, Map<String, String> params) {
        JsonNode body = calls.call(SYSTEM, "media", igUserId, () -> post(key, "/" + enc(igUserId) + "/media", params));
        return id(body, "el contenedor");
    }

    @Override
    public void upload(String key, String containerId, Path file) {
        calls.run(SYSTEM, "upload", containerId, () -> {
            try {
                long size = Files.size(file);
                HttpRequest request = HttpRequest.newBuilder(URI.create(uploadUrl + "/ig-api-upload/" + version + "/" + enc(containerId)))
                        .timeout(UPLOAD_TIMEOUT)
                        .header("Authorization", "OAuth " + key)
                        .header("offset", "0")
                        .header("file_size", Long.toString(size))
                        .POST(HttpRequest.BodyPublishers.ofFile(file)).build();
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                JsonNode body = parse(response.body());
                check(response.statusCode(), body);
                if (body.has("success") && !body.path("success").asBoolean(true)) {
                    throw new InstagramException(InstagramException.Kind.REJECTED,
                            "Meta no aceptó el vídeo: " + text(body.path("message")));
                }
            } catch (FileNotFoundException | java.nio.file.NoSuchFileException e) {
                throw new InstagramException(InstagramException.Kind.REJECTED, "No se encuentra el archivo " + file);
            } catch (IOException e) {
                throw new InstagramException(InstagramException.Kind.UNCERTAIN, "No se pudo subir el vídeo a Meta: " + e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new InstagramException(InstagramException.Kind.UNCERTAIN, "Subida a Meta interrumpida");
            }
        });
    }

    @Override
    public InstagramContainer container(String key, String containerId) {
        JsonNode body = calls.call(SYSTEM, "container", containerId, () -> get(key, "/" + enc(containerId), "status_code,status"));
        String code = body.path("status_code").asString("");
        InstagramContainerState state;
        try {
            state = InstagramContainerState.valueOf(code);
        } catch (IllegalArgumentException e) {
            return new InstagramContainer(InstagramContainerState.ERROR, "estado desconocido «" + code + "»");
        }
        return new InstagramContainer(state, text(body.path("status")));
    }

    @Override
    public java.util.List<InstagramAudio> searchMusic(String key, String igUserId, String query) {
        JsonNode body = calls.call(SYSTEM, "ig_audio", igUserId, () -> send(HttpRequest.newBuilder(URI.create(graphUrl + "/" + version
                + "/ig_audio?locale=es_ES&audio_type=music&user_id=" + enc(igUserId) + "&search_query=" + enc(query)))
                .timeout(TIMEOUT).header("Authorization", "OAuth " + key).header("Accept", "application/json").GET().build()));
        java.util.List<InstagramAudio> found = new java.util.ArrayList<>();
        for (JsonNode item : body.path("audio")) {
            String id = text(item.path("audio_id"));
            String title = text(item.path("title"));
            if (id != null && title != null) found.add(new InstagramAudio(id, title, text(item.path("display_artist"))));
        }
        return found;
    }

    @Override
    public String publish(String key, String igUserId, String containerId) {
        JsonNode body = calls.call(SYSTEM, "media_publish", igUserId,
                () -> post(key, "/" + enc(igUserId) + "/media_publish", Map.of("creation_id", containerId)));
        String id = text(body.path("id"));
        // Respuesta 200 sin identificador: no se sabe si se publicó
        if (id == null) throw new InstagramException(InstagramException.Kind.UNCERTAIN, "Meta respondió sin el identificador de la publicación");
        return id;
    }

    @Override
    public @Nullable String permalink(String key, String mediaId) {
        JsonNode body = calls.call(SYSTEM, "permalink", mediaId, () -> get(key, "/" + enc(mediaId), "permalink"));
        return text(body.path("permalink"));
    }

    /** Métricas de insights que se piden (v23.0: «views» sustituye a impresiones y reproducciones; «saved» son los guardados). */
    private static final java.util.List<String> INSIGHTS = java.util.List.of("views", "reach", "saved", "shares");

    @Override
    public InstagramMediaInsights mediaInsights(String key, String mediaId) {
        Map<String, Long> values = new java.util.HashMap<>();
        InstagramException first = null;
        // Una métrica que el tipo de publicación no admite hace fallar toda la petición: si pasa, se piden una a una
        try {
            readInsights(key, mediaId, String.join(",", INSIGHTS), values);
        } catch (InstagramException e) {
            if (e.kind() != InstagramException.Kind.REJECTED) throw e;
            first = e;
            for (String metric : INSIGHTS) {
                try {
                    readInsights(key, mediaId, metric, values);
                } catch (InstagramException single) {
                    if (single.kind() != InstagramException.Kind.REJECTED) throw single;
                }
            }
        }
        try {
            JsonNode counters = calls.call(SYSTEM, "media_counters", mediaId, () -> get(key, "/" + enc(mediaId), "like_count,comments_count"));
            count(counters.path("like_count")).ifPresent(v -> values.put("likes", v));
            count(counters.path("comments_count")).ifPresent(v -> values.put("comments", v));
        } catch (InstagramException e) {
            if (e.kind() != InstagramException.Kind.REJECTED) throw e;
            if (first == null) first = e;
        }
        if (values.isEmpty()) {
            throw first != null ? first : new InstagramException(InstagramException.Kind.REJECTED, "Meta no devolvió ninguna métrica");
        }
        return new InstagramMediaInsights(values.get("views"), values.get("reach"), values.get("likes"), values.get("comments"),
                values.get("saved"), values.get("shares"));
    }

    private void readInsights(String key, String mediaId, String metrics, Map<String, Long> into) {
        JsonNode body = calls.call(SYSTEM, "insights", mediaId, () -> send(HttpRequest.newBuilder(URI.create(graphUrl + "/" + version
                + "/" + enc(mediaId) + "/insights?locale=es_ES&metric=" + enc(metrics)))
                .timeout(TIMEOUT).header("Authorization", "OAuth " + key).header("Accept", "application/json").GET().build()));
        for (JsonNode item : body.path("data")) {
            String name = item.path("name").asString("");
            JsonNode value = item.path("values").path(0).path("value");
            if (!value.isNumber()) value = item.path("total_value").path("value");
            if (!name.isEmpty()) count(value).ifPresent(v -> into.put(name, v));
        }
    }

    private static java.util.Optional<Long> count(JsonNode node) {
        return node.isIntegralNumber() && node.asLong() >= 0 ? java.util.Optional.of(node.asLong()) : java.util.Optional.empty();
    }

    // ---------------------------------------------------------------- HTTP

    private JsonNode get(String key, String path, String fields) {
        return send(HttpRequest.newBuilder(URI.create(graphUrl + "/" + version + path + "?locale=es_ES&fields=" + enc(fields)))
                .timeout(TIMEOUT).header("Authorization", "OAuth " + key).header("Accept", "application/json").GET().build());
    }

    private JsonNode post(String key, String path, Map<String, String> form) {
        Map<String, String> withLocale = new java.util.LinkedHashMap<>(form);
        withLocale.putIfAbsent("locale", "es_ES");
        String body = withLocale.entrySet().stream().map(e -> enc(e.getKey()) + "=" + enc(e.getValue())).collect(Collectors.joining("&"));
        return send(HttpRequest.newBuilder(URI.create(graphUrl + "/" + version + path)).timeout(TIMEOUT)
                .header("Authorization", "OAuth " + key).header("Accept", "application/json")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build());
    }

    private JsonNode send(HttpRequest request) {
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode body = parse(response.body());
            check(response.statusCode(), body);
            return body;
        } catch (IOException e) {
            throw new InstagramException(InstagramException.Kind.UNCERTAIN, "No se pudo conectar con Meta: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InstagramException(InstagramException.Kind.UNCERTAIN, "Llamada a Meta interrumpida");
        }
    }

    private static void check(int code, JsonNode body) {
        if (code / 100 == 2) return;
        JsonNode error = body.path("error");
        String original = text(error.path("error_user_msg"));
        if (original == null) original = text(error.path("message"));
        int errorCode = error.path("code").asInt(0);
        int subcode = error.path("error_subcode").asInt(0);
        // El texto original de Meta solo va al registro; a Raúl se le da la traducción
        log.warn("Meta respondió {} (código {}, subcódigo {}): {}", code, errorCode, subcode, original);
        if (code == 401 || errorCode == 190) {
            throw new InstagramException(InstagramException.Kind.INVALID_KEY,
                    "Meta no acepta la clave: está caducada, revocada o mal pegada");
        }
        throw new InstagramException(code / 100 == 5 ? InstagramException.Kind.UNCERTAIN : InstagramException.Kind.REJECTED,
                MetaErrors.translate(code, errorCode, subcode));
    }

    private static String id(JsonNode body, String what) {
        String id = text(body.path("id"));
        if (id == null) throw new InstagramException(InstagramException.Kind.REJECTED, "Meta no devolvió el identificador de " + what);
        return id;
    }

    private JsonNode parse(@Nullable String body) {
        if (body == null || body.isBlank()) return json.createObjectNode();
        try {
            return json.readTree(body);
        } catch (JacksonException e) {
            return json.createObjectNode();
        }
    }

    private static @Nullable String text(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) return null;
        String s = node.asString("");
        return s.isBlank() ? null : s;
    }

    private static String trim(String url) { return url.endsWith("/") ? url.substring(0, url.length() - 1) : url; }

    private static String enc(String part) { return URLEncoder.encode(part, StandardCharsets.UTF_8); }
}
