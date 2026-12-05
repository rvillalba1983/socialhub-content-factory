package com.socialhub.publishing.adapter.out.publora;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.socialhub.publishing.adapter.out.LocalHttpServer;
import com.socialhub.publishing.adapter.out.LocalHttpServer.Reply;
import com.socialhub.publishing.adapter.out.LocalHttpServer.Request;
import com.socialhub.publishing.adapter.out.RecordedCalls;
import com.socialhub.publishing.domain.PubloraConnectionInfo;
import com.socialhub.publishing.domain.PubloraException;
import com.socialhub.publishing.domain.PubloraListedPost;
import com.socialhub.publishing.domain.PubloraMedia;
import com.socialhub.publishing.domain.PubloraPostState;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lo que {@link HttpPubloraGateway} pide a Publora y cómo entiende lo que contesta, contra un servidor local. Publora no
 * clasifica los errores: todos salen como {@link PubloraException} con su mensaje.
 */
class HttpPubloraGatewayTest {

    private static final Instant AT = Instant.parse("2026-12-10T18:00:00Z");

    final LocalHttpServer publora = new LocalHttpServer();
    final RecordedCalls recorded = new RecordedCalls();
    final HttpPubloraGateway gateway = new HttpPubloraGateway(publora.url() + "/", recorded.external());

    @TempDir Path folder;

    @AfterEach
    void stop() {
        Thread.interrupted(); // si una prueba deja el hilo interrumpido, que no pase a la siguiente
        publora.close();
    }

    private static PubloraException failure(Runnable call) {
        return catchThrowableOfType(PubloraException.class, call::run);
    }

    private static String message(Runnable call) {
        PubloraException e = failure(call);
        assertThat(e).as("falla con PubloraException").isNotNull();
        return e.getMessage();
    }

    private static Map<?, ?> json(Request request) {
        return JsonMapper.builder().build().readValue(request.text(), Map.class);
    }

    private List<String> asked() {
        return publora.requests().stream().map(r -> r.method() + " " + r.path()).toList();
    }

    // ---------------------------------------------------------------- lecturas

    @Test
    void readsTheConnectedAccounts() {
        publora.answer(Reply.ok("{\"connections\":["
                + "{\"platformId\":\"instagram-123\",\"username\":\"litoques\",\"displayName\":\"Litoques\",\"connectionStatus\":\"ok\"},"
                + "{\"platformId\":\"tiktok-9-8\",\"displayName\":\"TT\",\"connectionStatus\":\"RECONNECT_REQUIRED\"},"
                + "{\"platformId\":\"solo\",\"username\":\" \"},{\"platformId\":\"-raro\"},{\"platformId\":\"\"},{\"username\":\"sin id\"}]}"));
        assertThat(gateway.connections("CLAVE")).containsExactly(
                new PubloraConnectionInfo("instagram-123", "instagram", "litoques", "Litoques", true),
                new PubloraConnectionInfo("tiktok-9-8", "tiktok", null, "TT", false),
                new PubloraConnectionInfo("solo", "solo", null, null, true),
                new PubloraConnectionInfo("-raro", "-raro", null, null, true));
        Request request = publora.only();
        assertThat(request.method()).isEqualTo("GET");
        assertThat(request.path()).isEqualTo("/platform-connections");
        assertThat(request.header("x-publora-key")).isEqualTo("CLAVE");
        assertThat(request.header("x-publora-client")).isEqualTo("socialhub");
        assertThat(request.header("Accept")).isEqualTo("application/json");
        assertThat(request.header("Content-Type")).isNull();
        assertThat(request.header("Idempotency-Key")).isNull();
        assertThat(request.body()).isEmpty();
        assertThat(recorded.calls()).containsExactly("Publora | platform-connections | null");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{}", "no es JSON"})
    void anUnreadableAnswerGivesNoAccounts(String body) {
        publora.answer(Reply.ok(body));
        assertThat(gateway.connections("k")).isEmpty();
    }

    private static String listed(String id, String time, String targets) {
        return "{\"postGroupId\":\"" + id + "\",\"status\":\"scheduled\",\"content\":\"texto\"" + (time == null ? "" : ",\"scheduledTime\":\"" + time + "\"")
                + ",\"platforms\":[" + targets + "]}";
    }

    @Test
    void listsOnlyWhatFallsInsideTheDates() {
        Instant from = Instant.parse("2026-12-01T00:00:00Z");
        Instant to = Instant.parse("2026-12-08T00:00:00Z");
        String target = "{\"platform\":\"instagram\",\"platformId\":\"123\"}";
        publora.answer(Reply.ok("{\"posts\":["
                + listed("al-principio", "2026-12-01T00:00:00Z", target) + ","
                + listed("antes", "2026-11-30T23:59:59Z", target) + ","
                + listed("al-final", "2026-12-08T00:00:00Z", target) + ","
                + listed("sin-hora", null, target) + ","
                + listed("hora-rara", "mañana", target) + ","
                + listed("varias", "2026-12-02T10:00:00Z", "{\"platform\":\"tiktok\",\"platformId\":\"tiktok-9\",\"status\":\"published\"},"
                        + "{\"platformId\":\"suelto\"},{\"platform\":\"instagram\"}")
                + "]}"));
        assertThat(gateway.list("k", from, to)).containsExactly(
                new PubloraListedPost("al-principio", "instagram-123", from, "scheduled", "texto"),
                new PubloraListedPost("varias", "tiktok-9", Instant.parse("2026-12-02T10:00:00Z"), "published", "texto"),
                new PubloraListedPost("varias", "suelto", Instant.parse("2026-12-02T10:00:00Z"), "scheduled", "texto"));
        Request request = publora.only();
        assertThat(request.path()).isEqualTo("/list-posts");
        assertThat(request.query()).isEqualTo("page=1&limit=100&sortBy=scheduledTime&sortOrder=asc"
                + "&fromDate=2026-12-01T00%3A00%3A00Z&toDate=2026-12-08T00%3A00%3A00Z");
        assertThat(recorded.calls()).containsExactly("Publora | list-posts | página 1");
    }

    private static String page(int posts) {
        return "{\"posts\":[" + IntStream.range(0, posts)
                .mapToObj(i -> listed("g" + i, "2026-12-02T10:00:00Z", "{\"platformId\":\"x\"}")).collect(Collectors.joining(",")) + "]}";
    }

    @Test
    void asksForTheNextPageOnlyWhenOneIsFull() {
        publora.answer(request -> Reply.ok(page(request.params().get("page").equals("1") ? 100 : 99)));
        assertThat(gateway.list("k", Instant.parse("2026-12-01T00:00:00Z"), AT)).hasSize(199);
        assertThat(publora.requests()).extracting(r -> r.params().get("page")).containsExactly("1", "2");
        assertThat(recorded.calls()).contains("Publora | list-posts | página 2");
    }

    @Test
    void neverAsksForMoreThanTenPages() {
        publora.answer(Reply.ok(page(100)));
        assertThat(gateway.list("k", Instant.parse("2026-12-01T00:00:00Z"), AT)).hasSize(1000);
        assertThat(publora.requests()).hasSize(10);
    }

    @Test
    void readsTheStateOfAPost() {
        publora.answer(Reply.ok("{\"status\":\"published\",\"posts\":[{\"postedId\":\"p1\",\"permalink\":\"https://x/p1\"}]}"));
        assertThat(gateway.post("k", "g 1")).isEqualTo(new PubloraPostState("published", "p1", "https://x/p1", null));
        assertThat(publora.only().path()).isEqualTo("/get-post/g+1");
        assertThat(recorded.calls()).containsExactly("Publora | get-post | g 1");

        publora.answer(Reply.ok("{\"posts\":[{\"error\":\"roto\",\"errorMessage\":\"otro\"}]}"));
        assertThat(gateway.post("k", "g1")).isEqualTo(new PubloraPostState("", null, null, "roto"));
        publora.answer(Reply.ok("{\"posts\":[{\"errorMessage\":\"otro\"}]}"));
        assertThat(gateway.post("k", "g1").error()).isEqualTo("otro");
    }

    @Test
    void deletesAPost() {
        gateway.delete("CLAVE", "g/1");
        assertThat(publora.only().method()).isEqualTo("DELETE");
        assertThat(publora.only().path()).isEqualTo("/delete-post/g%2F1");
        assertThat(publora.only().header("x-publora-key")).isEqualTo("CLAVE");
        assertThat(publora.only().body()).isEmpty();
        assertThat(recorded.calls()).containsExactly("Publora | delete-post | g/1");
    }

    // ---------------------------------------------------------------- errores

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            401 | {"error":"lo que sea","code":"X"}     | Publora no acepta la clave de la API
            400 | {"error":"falta algo","code":"BAD"}   | Publora respondió 400 (BAD): falta algo
            403 | {"code":"PLAN"}                       | Publora respondió 403 (PLAN)
            422 | {"error":"falta algo"}                | Publora respondió 422: falta algo
            429 | {"error":" ","code":""}               | Publora respondió 429
            500 | <html>caído</html>                    | Publora respondió 500
            300 | {}                                    | Publora respondió 300
            """)
    void errorsAreNotClassifiedOnlyExplained(int status, String body, String expected) {
        publora.answer(Reply.of(status, body));
        assertThat(message(() -> gateway.connections("k"))).isEqualTo(expected);
        assertThat(recorded.calls()).containsExactly("Publora | platform-connections | null | error");
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 201, 299})
    void anySuccessCodeIsAccepted(int status) {
        publora.answer(Reply.of(status, "{\"status\":\"draft\"}"));
        assertThat(gateway.post("k", "g").status()).isEqualTo("draft");
    }

    @Test
    void redirectionsAreFollowed() {
        publora.answer(request -> request.path().equals("/get-post/g") ? Reply.redirect("/otro") : Reply.ok("{\"status\":\"draft\"}"));
        assertThat(gateway.post("k", "g").status()).isEqualTo("draft");
        assertThat(asked()).containsExactly("GET /get-post/g", "GET /otro");
    }

    @Test
    void ifPubloraCannotBeReachedItSaysSo() {
        var offline = new HttpPubloraGateway(LocalHttpServer.UNREACHABLE, recorded.external());
        assertThat(message(() -> offline.connections("k"))).startsWith("No se pudo conectar con Publora: ");
    }

    @Test
    void anInterruptedCallKeepsTheThreadInterrupted() {
        Thread.currentThread().interrupt();
        PubloraException e = failure(() -> gateway.connections("k"));
        assertThat(Thread.interrupted()).isTrue();
        assertThat(e.getMessage()).isEqualTo("Llamada a Publora interrumpida");
    }

    // ---------------------------------------------------------------- programar

    private PubloraMedia photo() throws IOException {
        return new PubloraMedia(Files.writeString(folder.resolve("foto.jpg"), "imagen"), "image/jpeg", false);
    }

    /** Publora que contesta bien a todo; {@code change} puede cambiar una respuesta concreta. */
    private void working(Function<Request, Reply> change) {
        publora.answer(request -> {
            Reply other = change.apply(request);
            if (other != null) return other;
            if (request.path().equals("/create-post")) return Reply.ok("{\"postGroupId\":\"g1\"}");
            if (request.path().equals("/get-upload-url")) {
                String name = (String) json(request).get("fileName");
                return Reply.ok("{\"uploadUrl\":\"" + publora.url() + "/subida/" + name + "\",\"mediaId\":\"m " + name + "\"}");
            }
            return Reply.ok("{}");
        });
    }

    private String schedule(Map<String, Object> settings, PubloraMedia... media) {
        return gateway.schedule("CLAVE", "instagram-123", "texto", settings, List.of(media), AT, "una-vez");
    }

    @Test
    void schedulingCreatesTheDraftUploadsTheFilesAndOnlyThenSchedulesIt() throws IOException {
        PubloraMedia photo = photo();
        PubloraMedia video = new PubloraMedia(Files.writeString(folder.resolve("reel.mp4"), "vídeo"), "video/mp4", true);
        working(request -> null);
        assertThat(schedule(Map.of(), photo, video)).isEqualTo("g1");

        assertThat(asked()).containsExactly("POST /create-post",
                "POST /get-upload-url", "PUT /subida/foto.jpg", "POST /complete-media/m+foto.jpg",
                "POST /get-upload-url", "PUT /subida/reel.mp4", "POST /complete-media/m+reel.mp4",
                "PUT /update-post/g1");
        List<Request> requests = publora.requests();
        Request create = requests.getFirst();
        assertThat(create.header("Idempotency-Key")).isEqualTo("una-vez");
        assertThat(create.header("Content-Type")).isEqualTo("application/json");
        assertThat(json(create)).isEqualTo(Map.of("content", "texto", "platforms", List.of("instagram-123")));
        assertThat(json(requests.get(1))).isEqualTo(
                Map.of("fileName", "foto.jpg", "contentType", "image/jpeg", "type", "image", "postGroupId", "g1"));
        assertThat(json(requests.get(4))).isEqualTo(
                Map.of("fileName", "reel.mp4", "contentType", "video/mp4", "type", "video", "postGroupId", "g1"));
        Request upload = requests.get(2);
        assertThat(upload.header("Content-Type")).isEqualTo("image/jpeg");
        assertThat(upload.header("x-publora-key")).as("la clave no viaja a la dirección de subida").isNull();
        assertThat(upload.body()).isEqualTo(Files.readAllBytes(photo.file()));
        assertThat(json(requests.get(3))).isEmpty();
        assertThat(json(requests.getLast())).isEqualTo(Map.of("status", "scheduled", "scheduledTime", "2026-12-10T18:00:00Z"));
        assertThat(requests).filteredOn(r -> r.header("Idempotency-Key") != null).containsExactly(create);
        assertThat(recorded.calls()).containsExactly("Publora | create-post | instagram-123",
                "Publora | get-upload-url | foto.jpg", "Publora | upload | foto.jpg", "Publora | complete-media | foto.jpg",
                "Publora | get-upload-url | reel.mp4", "Publora | upload | reel.mp4", "Publora | complete-media | reel.mp4",
                "Publora | update-post | g1");
    }

    @Test
    void theSettingsOfTheNetworkTravelWithTheDraft() {
        working(request -> null);
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("tiktok", Map.of("privacy", "public"));
        schedule(settings);
        assertThat(json(publora.requests().getFirst()).get("platformSettings")).isEqualTo(settings);
        assertThat(asked()).containsExactly("POST /create-post", "PUT /update-post/g1");
    }

    @Test
    void withoutAnIdentifierThereIsNothingToClean() {
        publora.answer(Reply.ok("{}"));
        assertThat(message(() -> schedule(Map.of()))).isEqualTo("Publora no devolvió el identificador de la publicación");
        assertThat(publora.requests()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"mediaId\":\"m\"}", "{\"uploadUrl\":\"http://127.0.0.1:1/x\"}"})
    void withoutAPlaceToUploadTheDraftIsDeleted(String answer) throws IOException {
        PubloraMedia photo = photo();
        working(request -> request.path().equals("/get-upload-url") ? Reply.ok(answer) : null);
        assertThat(message(() -> schedule(Map.of(), photo))).isEqualTo("Publora no dio dónde subir foto.jpg");
        assertThat(asked()).containsExactly("POST /create-post", "POST /get-upload-url", "DELETE /delete-post/g1");
    }

    @ParameterizedTest
    @ValueSource(ints = {300, 403, 500})
    void aRefusedUploadDeletesTheDraft(int status) throws IOException {
        PubloraMedia photo = photo();
        working(request -> request.path().startsWith("/subida/") ? Reply.of(status, "{}") : null);
        assertThat(message(() -> schedule(Map.of(), photo))).isEqualTo("No se pudo subir foto.jpg a Publora (HTTP " + status + ")");
        assertThat(asked()).containsExactly("POST /create-post", "POST /get-upload-url", "PUT /subida/foto.jpg", "DELETE /delete-post/g1");
    }

    @ParameterizedTest
    @ValueSource(ints = {201, 204, 299})
    void anySuccessCodeOfTheUploadIsAccepted(int status) throws IOException {
        PubloraMedia photo = photo();
        working(request -> request.path().startsWith("/subida/") ? Reply.of(status, "") : null);
        assertThat(schedule(Map.of(), photo)).isEqualTo("g1");
    }

    @Test
    void theUploadFollowsRedirections() throws IOException {
        PubloraMedia photo = photo();
        working(request -> request.path().equals("/subida/foto.jpg")
                ? new Reply(307, "", Map.of("Location", "/otra-subida")) : null);
        assertThat(schedule(Map.of(), photo)).isEqualTo("g1");
        assertThat(asked()).contains("PUT /subida/foto.jpg", "PUT /otra-subida");
    }

    @Test
    void aMissingFileDeletesTheDraft() {
        PubloraMedia missing = new PubloraMedia(folder.resolve("no-esta.jpg"), "image/jpeg", false);
        working(request -> null);
        assertThat(message(() -> schedule(Map.of(), missing))).isEqualTo("No se encuentra el archivo " + missing.file());
        assertThat(asked()).containsExactly("POST /create-post", "POST /get-upload-url", "DELETE /delete-post/g1");
    }

    @Test
    void anUploadThatCannotBeSentDeletesTheDraft() throws IOException {
        PubloraMedia photo = photo();
        working(request -> request.path().equals("/get-upload-url")
                ? Reply.ok("{\"uploadUrl\":\"" + LocalHttpServer.UNREACHABLE + "/x\",\"mediaId\":\"m\"}") : null);
        assertThat(message(() -> schedule(Map.of(), photo))).startsWith("No se pudo subir foto.jpg a Publora: ");
        assertThat(asked()).containsExactly("POST /create-post", "POST /get-upload-url", "DELETE /delete-post/g1");
    }

    @Test
    void anInterruptedUploadKeepsTheThreadInterruptedAndDeletesTheDraft() throws IOException {
        PubloraMedia photo = photo();
        Thread caller = Thread.currentThread();
        CountDownLatch done = new CountDownLatch(1);
        working(request -> {
            if (!request.path().startsWith("/subida/")) return null;
            caller.interrupt(); // el que sube está esperando esta respuesta
            await(done);
            return Reply.ok("{}");
        });
        PubloraException e = failure(() -> schedule(Map.of(), photo));
        boolean interrupted = Thread.interrupted();
        done.countDown();
        assertThat(interrupted).isTrue();
        assertThat(e.getMessage()).isEqualTo("Subida interrumpida");
        // El borrador se borra aunque el hilo llegue interrumpido: no se queda en Publora (decisión 131)
        assertThat(asked()).containsExactly("POST /create-post", "POST /get-upload-url", "PUT /subida/foto.jpg",
                "DELETE /delete-post/g1");
        assertThat(recorded.calls()).endsWith("Publora | delete-post | g1");
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void ifTheDraftCannotBeScheduledItIsDeleted() {
        working(request -> request.path().startsWith("/update-post/") ? Reply.of(500, "{}") : null);
        assertThat(message(() -> schedule(Map.of()))).isEqualTo("Publora respondió 500");
        assertThat(asked()).containsExactly("POST /create-post", "PUT /update-post/g1", "DELETE /delete-post/g1");
    }

    @ParameterizedTest
    @CsvSource({"500", "401"})
    void aFailedCleanUpDoesNotHideTheFirstError(int cleanUp) {
        working(request -> request.path().startsWith("/update-post/") ? Reply.of(400, "{\"error\":\"la hora\"}")
                : request.path().startsWith("/delete-post/") ? Reply.of(cleanUp, "{}") : null);
        assertThat(message(() -> schedule(Map.of()))).isEqualTo("Publora respondió 400: la hora");
        assertThat(asked()).endsWith("DELETE /delete-post/g1");
    }
}
