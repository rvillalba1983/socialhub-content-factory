package com.socialhub.publishing.adapter.out.publora;

import static com.socialhub.publishing.adapter.out.http.ApiHttp.TIMEOUT;
import static com.socialhub.publishing.adapter.out.http.ApiHttp.encode;
import static com.socialhub.publishing.adapter.out.http.ApiHttp.text;
import static com.socialhub.publishing.adapter.out.http.ApiHttp.withoutTrailingSlash;

import com.socialhub.platform.observability.ExternalCalls;
import com.socialhub.publishing.adapter.out.http.ApiHttp;
import com.socialhub.publishing.adapter.out.http.ApiHttp.NoReply;
import com.socialhub.publishing.adapter.out.http.ApiHttp.Reply;
import com.socialhub.publishing.domain.PubloraConnectionInfo;
import com.socialhub.publishing.domain.PubloraException;
import com.socialhub.publishing.domain.PubloraGateway;
import com.socialhub.publishing.domain.PubloraListedPost;
import com.socialhub.publishing.domain.PubloraMedia;
import com.socialhub.publishing.domain.PubloraPostState;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Cliente de la API REST de Publora con el {@link HttpClient} de Java (sin librerías nuevas). Cada llamada queda en
 * «Operaciones externas» con el sistema «Publora». La clave va en la cabecera {@code x-publora-key} y nunca se
 * escribe en los registros.
 */
@Slf4j
@Component
class HttpPubloraGateway implements PubloraGateway {

    static final String SYSTEM = "Publora";
    private static final Duration UPLOAD_TIMEOUT = Duration.ofMinutes(10);
    private static final NoReply NO_REPLY = new NoReply(e -> new PubloraException("No se pudo conectar con Publora: " + e.getMessage()),
            () -> new PubloraException("Llamada a Publora interrumpida"));

    private final String baseUrl;
    private final ExternalCalls calls;
    private final ApiHttp api = new ApiHttp(HttpClient.Redirect.NORMAL);

    HttpPubloraGateway(@Value("${socialhub.publora.base-url:https://api.publora.com/api/v1}") String baseUrl, ExternalCalls calls) {
        this.baseUrl = withoutTrailingSlash(baseUrl);
        this.calls = calls;
    }

    @Override
    public List<PubloraConnectionInfo> connections(String key) {
        JsonNode body = calls.call(SYSTEM, "platform-connections", null, () -> send(key, "GET", "/platform-connections", null, null));
        List<PubloraConnectionInfo> list = new ArrayList<>();
        for (JsonNode c : body.path("connections")) {
            String id = c.path("platformId").asString("");
            if (id.isEmpty()) continue;
            int dash = id.indexOf('-');
            String platform = dash > 0 ? id.substring(0, dash) : id;
            boolean usable = !"reconnect_required".equalsIgnoreCase(text(c.path("connectionStatus")));
            list.add(new PubloraConnectionInfo(id, platform, text(c.path("username")), text(c.path("displayName")), usable));
        }
        return list;
    }

    @Override
    public String schedule(String key, String connectionId, String content, Map<String, Object> platformSettings,
                           List<PubloraMedia> media, Instant at, String idempotencyKey) {
        Map<String, Object> draft = new LinkedHashMap<>();
        draft.put("content", content);
        draft.put("platforms", List.of(connectionId));
        if (!platformSettings.isEmpty()) draft.put("platformSettings", platformSettings);
        JsonNode created = calls.call(SYSTEM, "create-post", connectionId,
                () -> send(key, "POST", "/create-post", draft, idempotencyKey));
        String group = created.path("postGroupId").asString("");
        if (group.isEmpty()) throw new PubloraException("Publora no devolvió el identificador de la publicación");
        try {
            for (PubloraMedia m : media) upload(key, group, m);
            Map<String, Object> schedule = new LinkedHashMap<>();
            schedule.put("status", "scheduled");
            schedule.put("scheduledTime", at.toString());
            calls.call(SYSTEM, "update-post", group, () -> send(key, "PUT", "/update-post/" + encode(group), schedule, null));
            return group;
        } catch (RuntimeException e) {
            deleteDraft(key, group);
            throw e;
        }
    }

    /**
     * Borra el borrador tras un error al programarlo. Si el hilo llega interrumpido (por ejemplo, al cerrar SocialHub
     * durante una subida), la interrupción se quita para que la llamada pueda salir y se vuelve a poner después.
     */
    private void deleteDraft(String key, String group) {
        boolean interrupted = Thread.interrupted();
        try {
            delete(key, group);
        } catch (RuntimeException cleanup) {
            log.warn("Publora: no se pudo borrar el borrador {} tras el error: {}", group, cleanup.getMessage());
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    private void upload(String key, String group, PubloraMedia m) {
        String name = m.file().getFileName().toString();
        Map<String, Object> ask = Map.of("fileName", name, "contentType", m.contentType(),
                "type", m.video() ? "video" : "image", "postGroupId", group);
        JsonNode url = calls.call(SYSTEM, "get-upload-url", name, () -> send(key, "POST", "/get-upload-url", ask, null));
        String uploadUrl = url.path("uploadUrl").asString("");
        String mediaId = url.path("mediaId").asString("");
        if (uploadUrl.isEmpty() || mediaId.isEmpty()) throw new PubloraException("Publora no dio dónde subir " + name);
        calls.run(SYSTEM, "upload", name, () -> {
            Reply reply = api.send(uploadRequest(uploadUrl, name, m), new NoReply(e -> uploadFailure(name, m, e),
                    () -> new PubloraException("Subida interrumpida")));
            if (!reply.ok()) throw new PubloraException("No se pudo subir " + name + " a Publora (HTTP " + reply.status() + ")");
        });
        calls.call(SYSTEM, "complete-media", name, () -> send(key, "POST", "/complete-media/" + encode(mediaId), Map.of(), null));
    }

    private static HttpRequest uploadRequest(String uploadUrl, String name, PubloraMedia m) {
        try {
            return HttpRequest.newBuilder(URI.create(uploadUrl)).timeout(UPLOAD_TIMEOUT)
                    .header("Content-Type", m.contentType()).PUT(HttpRequest.BodyPublishers.ofFile(m.file())).build();
        } catch (FileNotFoundException e) {
            throw uploadFailure(name, m, e);
        }
    }

    private static PubloraException uploadFailure(String name, PubloraMedia m, IOException e) {
        if (e instanceof FileNotFoundException) return new PubloraException("No se encuentra el archivo " + m.file());
        return new PubloraException("No se pudo subir " + name + " a Publora: " + e.getMessage());
    }

    @Override
    public List<PubloraListedPost> list(String key, Instant from, Instant to) {
        List<PubloraListedPost> list = new ArrayList<>();
        for (int page = 1; page <= 10; page++) {
            String query = "/list-posts?page=" + page + "&limit=100&sortBy=scheduledTime&sortOrder=asc&fromDate="
                    + encode(from.toString()) + "&toDate=" + encode(to.toString());
            JsonNode body = calls.call(SYSTEM, "list-posts", "página " + page, () -> send(key, "GET", query, null, null));
            JsonNode posts = body.path("posts");
            for (JsonNode p : posts) {
                String when = text(p.path("scheduledTime"));
                if (when == null) continue;
                Instant at;
                try {
                    at = Instant.parse(when);
                } catch (java.time.format.DateTimeParseException e) {
                    continue;
                }
                if (at.isBefore(from) || !at.isBefore(to)) continue;
                for (JsonNode target : p.path("platforms")) {
                    String id = text(target.path("platformId"));
                    String platform = text(target.path("platform"));
                    if (id == null) continue;
                    String connection = platform != null && !id.startsWith(platform + "-") ? platform + "-" + id : id;
                    String status = text(target.path("status"));
                    list.add(new PubloraListedPost(p.path("postGroupId").asString(""), connection, at,
                            status != null ? status : p.path("status").asString(""), text(p.path("content"))));
                }
            }
            if (posts.size() < 100) break;
        }
        return list;
    }

    @Override
    public PubloraPostState post(String key, String postGroupId) {
        JsonNode body = calls.call(SYSTEM, "get-post", postGroupId, () -> send(key, "GET", "/get-post/" + encode(postGroupId), null, null));
        String status = body.path("status").asString("");
        JsonNode first = body.path("posts").path(0);
        String error = text(first.path("error"));
        if (error == null) error = text(first.path("errorMessage"));
        return new PubloraPostState(status, text(first.path("postedId")), text(first.path("permalink")), error);
    }

    @Override
    public void delete(String key, String postGroupId) {
        calls.call(SYSTEM, "delete-post", postGroupId, () -> send(key, "DELETE", "/delete-post/" + encode(postGroupId), null, null));
    }

    // ---------------------------------------------------------------- HTTP

    private JsonNode send(String key, String method, String path, @Nullable Object body, @Nullable String idempotencyKey) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(TIMEOUT)
                .header("x-publora-key", key)
                .header("x-publora-client", "socialhub")
                .header("Accept", "application/json");
        if (idempotencyKey != null) request.header("Idempotency-Key", idempotencyKey);
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json").method(method, ApiHttp.json(body));
        }
        Reply reply = api.send(request.build(), NO_REPLY);
        if (reply.status() == 401) throw new PubloraException("Publora no acepta la clave de la API");
        if (!reply.ok()) {
            String error = text(reply.body().path("error"));
            String reason = text(reply.body().path("code"));
            throw new PubloraException("Publora respondió " + reply.status()
                    + (reason == null ? "" : " (" + reason + ")") + (error == null ? "" : ": " + error));
        }
        return reply.body();
    }
}
