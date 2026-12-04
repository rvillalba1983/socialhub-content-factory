package com.socialhub.publishing.adapter.out.instagram;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.socialhub.publishing.adapter.out.LocalHttpServer;
import com.socialhub.publishing.adapter.out.LocalHttpServer.Reply;
import com.socialhub.publishing.adapter.out.LocalHttpServer.Request;
import com.socialhub.publishing.adapter.out.RecordedCalls;
import com.socialhub.publishing.domain.InstagramContainer;
import com.socialhub.publishing.domain.InstagramContainerState;
import com.socialhub.publishing.domain.InstagramException;
import com.socialhub.publishing.domain.InstagramException.Kind;
import com.socialhub.publishing.domain.InstagramMediaInsights;
import com.socialhub.publishing.domain.InstagramQuota;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

/** Lo que {@link HttpInstagramGateway} pide a Meta y cómo entiende lo que contesta, contra un servidor local. */
class HttpInstagramGatewayTest {

    private static final String PERMISSIONS =
            "a la clave le faltan permisos (hacen falta instagram_basic e instagram_content_publish) o la cuenta no está asignada a la clave";
    private static final String BAD_KEY = "Meta no acepta la clave: está caducada, revocada o mal pegada";

    final LocalHttpServer meta = new LocalHttpServer();
    final LocalHttpServer upload = new LocalHttpServer();
    final RecordedCalls recorded = new RecordedCalls();
    final HttpInstagramGateway gateway = new HttpInstagramGateway(meta.url() + "/", upload.url() + "/", "v23.0", recorded.external());

    @TempDir Path folder;

    @AfterEach
    void stop() {
        Thread.interrupted(); // si una prueba deja el hilo interrumpido, que no pase a la siguiente
        meta.close();
        upload.close();
    }

    private static InstagramException failure(Runnable call) {
        return catchThrowableOfType(InstagramException.class, call::run);
    }

    private static void assertFailure(Runnable call, Kind kind, String message) {
        InstagramException e = failure(call);
        assertThat(e).as("falla con InstagramException").isNotNull();
        assertThat(e.kind()).isEqualTo(kind);
        assertThat(e.getMessage()).isEqualTo(message);
    }

    // ---------------------------------------------------------------- lecturas

    @Test
    void asksWhoTheKeyIsWithTheKeyInTheHeader() {
        meta.answer(Reply.ok("{\"id\":\"42\",\"name\":\"Raúl\"}"));
        var me = gateway.me("CLAVE");
        assertThat(me.id()).isEqualTo("42");
        assertThat(me.name()).isEqualTo("Raúl");
        Request request = meta.only();
        assertThat(request.method()).isEqualTo("GET");
        assertThat(request.path()).isEqualTo("/v23.0/me");
        assertThat(request.query()).isEqualTo("locale=es_ES&fields=id%2Cname");
        assertThat(request.header("Authorization")).isEqualTo("OAuth CLAVE");
        assertThat(request.header("Accept")).isEqualTo("application/json");
        assertThat(recorded.calls()).containsExactly("Instagram | me | null");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"id\":\"42\",\"name\":\"  \"}", "{\"id\":\"42\",\"name\":null}", "", "   ", "no es JSON"})
    void aMissingNameOrAnUnreadableAnswerLeavesItEmpty(String body) {
        meta.answer(Reply.ok(body));
        var me = gateway.me("CLAVE");
        assertThat(me.name()).isNull();
        assertThat(me.id()).isEqualTo(body.contains("42") ? "42" : "");
    }

    @Test
    void readsTheAccountAndFailsWithoutItsUserName() {
        meta.answer(Reply.ok("{\"id\":\"1784\",\"username\":\"litoques\"}"));
        var account = gateway.account("k", "17 84");
        assertThat(account.id()).isEqualTo("1784");
        assertThat(account.username()).isEqualTo("litoques");
        assertThat(meta.only().path()).isEqualTo("/v23.0/17+84");
        assertThat(meta.only().query()).isEqualTo("locale=es_ES&fields=id%2Cusername");

        meta.answer(Reply.ok("{\"username\":\"litoques\"}"));
        assertThat(gateway.account("k", "1784").id()).isEqualTo("1784");

        meta.answer(Reply.ok("{\"id\":\"1784\"}"));
        assertFailure(() -> gateway.account("k", "1784"), Kind.REJECTED, "Meta no devolvió el @usuario de la cuenta 1784");
        assertThat(recorded.calls()).contains("Instagram | account | 1784");
    }

    @Test
    void readsThePublishingQuotaWithItsDefaults() {
        meta.answer(Reply.ok("{\"data\":[{\"quota_usage\":7,\"config\":{\"quota_total\":50}}]}"));
        assertThat(gateway.publishingLimit("k", "1784")).isEqualTo(new InstagramQuota(7, 50));
        assertThat(meta.only().path()).isEqualTo("/v23.0/1784/content_publishing_limit");
        assertThat(meta.only().params()).containsEntry("fields", "quota_usage,config");

        meta.answer(Reply.ok("{\"data\":[]}"));
        assertThat(gateway.publishingLimit("k", "1784")).isEqualTo(new InstagramQuota(0, 100));
        assertThat(recorded.calls()).contains("Instagram | content_publishing_limit | 1784");
    }

    @ParameterizedTest
    @CsvSource({"IN_PROGRESS", "FINISHED", "ERROR", "EXPIRED", "PUBLISHED"})
    void readsTheStateOfAContainer(String code) {
        meta.answer(Reply.ok("{\"status_code\":\"" + code + "\",\"status\":\"detalle\"}"));
        assertThat(gateway.container("k", "c-1")).isEqualTo(new InstagramContainer(InstagramContainerState.valueOf(code), "detalle"));
        assertThat(meta.only().path()).isEqualTo("/v23.0/c-1");
        assertThat(meta.only().params()).containsEntry("fields", "status_code,status");
        assertThat(recorded.calls()).containsExactly("Instagram | container | c-1");
    }

    @Test
    void anUnknownContainerStateIsAnError() {
        meta.answer(Reply.ok("{\"status_code\":\"RARO\",\"status\":\"x\"}"));
        assertThat(gateway.container("k", "c-1"))
                .isEqualTo(new InstagramContainer(InstagramContainerState.ERROR, "estado desconocido «RARO»"));
        meta.answer(Reply.ok("{}"));
        assertThat(gateway.container("k", "c-1"))
                .isEqualTo(new InstagramContainer(InstagramContainerState.ERROR, "estado desconocido «»"));
    }

    @Test
    void readsThePermalinkIfThereIsOne() {
        meta.answer(Reply.ok("{\"permalink\":\"https://instagram.com/p/1\"}"));
        assertThat(gateway.permalink("k", "m-1")).isEqualTo("https://instagram.com/p/1");
        assertThat(meta.only().params()).containsEntry("fields", "permalink");
        meta.answer(Reply.ok("{}"));
        assertThat(gateway.permalink("k", "m-1")).isNull();
        assertThat(recorded.calls()).contains("Instagram | permalink | m-1");
    }

    @Test
    void searchingMusicIsRecordedAndSoundsWithoutIdOrTitleAreIgnored() {
        meta.answer(Reply.ok("{\"audio\":[{\"audio_id\":\"1\"},{\"title\":\"t\"},{\"audio_id\":\"2\",\"title\":\"Púa\"}]}"));
        assertThat(gateway.searchMusic("k", "1784", "a b")).singleElement().satisfies(a -> assertThat(a.id()).isEqualTo("2"));
        assertThat(meta.only().path()).isEqualTo("/v23.0/ig_audio");
        assertThat(meta.only().query()).isEqualTo("locale=es_ES&audio_type=music&user_id=1784&search_query=a+b");
        assertThat(meta.only().header("Accept")).isEqualTo("application/json");
        assertThat(recorded.calls()).containsExactly("Instagram | ig_audio | 1784");
    }

    // ---------------------------------------------------------------- escrituras

    @Test
    void createsAContainerWithAFormAndSpanishMessages() {
        meta.answer(Reply.ok("{\"id\":\"c-9\"}"));
        Map<String, String> params = new LinkedHashMap<>();
        params.put("image_url", "https://x/y z.jpg");
        params.put("caption", "Púa & más");
        assertThat(gateway.createContainer("CLAVE", "1784", params)).isEqualTo("c-9");
        Request request = meta.only();
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.path()).isEqualTo("/v23.0/1784/media");
        assertThat(request.query()).isNull();
        assertThat(request.header("Authorization")).isEqualTo("OAuth CLAVE");
        assertThat(request.header("Accept")).isEqualTo("application/json");
        assertThat(request.header("Content-Type")).isEqualTo("application/x-www-form-urlencoded");
        assertThat(request.text()).isEqualTo("image_url=https%3A%2F%2Fx%2Fy+z.jpg&caption=P%C3%BAa+%26+m%C3%A1s&locale=es_ES");
        assertThat(params).as("no toca el mapa que recibe").doesNotContainKey("locale");
        assertThat(recorded.calls()).containsExactly("Instagram | media | 1784");
    }

    @Test
    void aLocaleGivenByTheCallerIsRespected() {
        meta.answer(Reply.ok("{\"id\":\"c-9\"}"));
        gateway.createContainer("k", "1784", Map.of("locale", "en_US"));
        assertThat(meta.only().text()).isEqualTo("locale=en_US");
    }

    @Test
    void aContainerWithoutIdIsRejected() {
        meta.answer(Reply.ok("{}"));
        assertFailure(() -> gateway.createContainer("k", "1784", Map.of()), Kind.REJECTED,
                "Meta no devolvió el identificador de el contenedor");
    }

    @Test
    void publishesAndWithoutIdItCannotKnowWhetherItPublished() {
        meta.answer(Reply.ok("{\"id\":\"m-7\"}"));
        assertThat(gateway.publish("k", "1784", "c-9")).isEqualTo("m-7");
        assertThat(meta.only().path()).isEqualTo("/v23.0/1784/media_publish");
        assertThat(meta.only().form()).containsExactly(Map.entry("creation_id", "c-9"), Map.entry("locale", "es_ES"));
        meta.answer(Reply.ok("{}"));
        assertFailure(() -> gateway.publish("k", "1784", "c-9"), Kind.UNCERTAIN, "Meta respondió sin el identificador de la publicación");
        assertThat(recorded.calls()).contains("Instagram | media_publish | 1784");
    }

    // ---------------------------------------------------------------- clasificación de errores

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            401 | {}                                              | INVALID_KEY | BAD_KEY
            400 | {"error":{"code":190}}                          | INVALID_KEY | BAD_KEY
            500 | {"error":{"code":190}}                          | INVALID_KEY | BAD_KEY
            401 | {"error":{"code":10}}                           | INVALID_KEY | BAD_KEY
            400 | {"error":{"code":10}}                           | REJECTED    | PERMISSIONS
            403 | {"error":{"code":200}}                          | REJECTED    | PERMISSIONS
            400 | {"error":{"code":4}}                            | REJECTED    | Meta limita las llamadas (demasiadas peticiones seguidas): espera un rato
            400 | {"error":{"code":100,"error_subcode":2207010}}  | REJECTED    | Meta no la acepta: el texto es demasiado largo para Instagram
            400 | {"error":{"code":1,"error_subcode":5}}          | REJECTED    | Meta respondió con un error (código 1, subcódigo 5): el detalle está en «Operaciones externas»
            404 | no es JSON                                      | REJECTED    | Meta respondió con un error (código 0): el detalle está en «Operaciones externas»
            499 | {}                                              | REJECTED    | Meta respondió con un error (código 0): el detalle está en «Operaciones externas»
            500 | {}                                              | UNCERTAIN   | Meta tuvo un fallo interno (error 500)
            503 | <html>caído</html>                              | UNCERTAIN   | Meta tuvo un fallo interno (error 503)
            599 | {"error":{"code":4}}                            | UNCERTAIN   | Meta limita las llamadas (demasiadas peticiones seguidas): espera un rato
            """)
    void classifiesTheErrorsOfMeta(int status, String body, Kind kind, String message) {
        meta.answer(Reply.of(status, body));
        String expected = message.equals("BAD_KEY") ? BAD_KEY : message.equals("PERMISSIONS") ? PERMISSIONS : message;
        assertFailure(() -> gateway.me("k"), kind, expected);
        assertThat(recorded.calls()).containsExactly("Instagram | me | null | error");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"error":{"error_user_msg":"para la persona","message":"técnico","code":100}} | para la persona
            {"error":{"message":"técnico","code":100}}                                   | técnico
            """)
    void theOriginalTextOfMetaOnlyGoesToTheLogAndWithoutTheKey(String body, String logged) {
        Logger logger = (Logger) LoggerFactory.getLogger(HttpInstagramGateway.class);
        ListAppender<ILoggingEvent> events = new ListAppender<>();
        events.start();
        logger.addAppender(events);
        try {
            meta.answer(Reply.of(400, body));
            assertThat(failure(() -> gateway.me("CLAVE-SECRETA")).getMessage()).doesNotContain(logged);
        } finally {
            logger.detachAppender(events);
        }
        assertThat(events.list).extracting(ILoggingEvent::getFormattedMessage)
                .containsExactly("Meta respondió 400 (código 100, subcódigo 0): " + logged)
                .noneMatch(line -> line.contains("CLAVE-SECRETA"));
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 201, 299})
    void anySuccessCodeIsAccepted(int status) {
        meta.answer(Reply.of(status, "{\"id\":\"42\",\"error\":{\"code\":190}}"));
        assertThat(gateway.me("k").id()).isEqualTo("42");
    }

    @Test
    void redirectionsAreNotFollowed() {
        meta.answer(request -> request.path().endsWith("/me") ? Reply.redirect("/otro") : Reply.ok("{\"id\":\"42\"}"));
        assertFailure(() -> gateway.me("k"), Kind.REJECTED, "Meta respondió con un error (código 0): el detalle está en «Operaciones externas»");
        assertThat(meta.requests()).hasSize(1);
    }

    @Test
    void ifMetaCannotBeReachedNothingIsKnown() {
        var offline = new HttpInstagramGateway(LocalHttpServer.UNREACHABLE, LocalHttpServer.UNREACHABLE, "v23.0", recorded.external());
        InstagramException e = failure(() -> offline.me("k"));
        assertThat(e.kind()).isEqualTo(Kind.UNCERTAIN);
        assertThat(e.getMessage()).startsWith("No se pudo conectar con Meta: ");
    }

    @Test
    void anInterruptedCallKeepsTheThreadInterrupted() {
        Thread.currentThread().interrupt();
        InstagramException e = failure(() -> gateway.me("k"));
        assertThat(Thread.interrupted()).isTrue();
        assertThat(e.kind()).isEqualTo(Kind.UNCERTAIN);
        assertThat(e.getMessage()).isEqualTo("Llamada a Meta interrumpida");
    }

    // ---------------------------------------------------------------- subida de vídeo

    private Path video() throws IOException {
        return Files.writeString(folder.resolve("reel.mp4"), "vídeo");
    }

    @Test
    void uploadsTheVideoToTheUploadAddressWithItsSize() throws IOException {
        Path video = video();
        upload.answer(Reply.ok("{\"success\":true}"));
        gateway.upload("CLAVE", "c 9", video);
        Request request = upload.only();
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.path()).isEqualTo("/ig-api-upload/v23.0/c+9");
        assertThat(request.header("Authorization")).isEqualTo("OAuth CLAVE");
        assertThat(request.header("offset")).isEqualTo("0");
        assertThat(request.header("file_size")).isEqualTo(Long.toString(Files.size(video)));
        assertThat(request.body()).isEqualTo(Files.readAllBytes(video));
        assertThat(meta.requests()).isEmpty();
        assertThat(recorded.calls()).containsExactly("Instagram | upload | c 9");
    }

    @Test
    void anUploadAnswerWithoutSuccessFieldIsAccepted() throws IOException {
        upload.answer(Reply.ok(""));
        gateway.upload("k", "c-9", video());
        assertThat(upload.requests()).hasSize(1);
    }

    @Test
    void anUploadThatMetaDoesNotAcceptIsRejected() throws IOException {
        Path video = video();
        upload.answer(Reply.ok("{\"success\":false,\"message\":\"demasiado largo\"}"));
        assertFailure(() -> gateway.upload("k", "c-9", video), Kind.REJECTED, "Meta no aceptó el vídeo: demasiado largo");
    }

    @ParameterizedTest
    @CsvSource({"401,INVALID_KEY", "400,REJECTED", "502,UNCERTAIN"})
    void uploadErrorsAreClassifiedLikeTheRest(int status, Kind kind) throws IOException {
        Path video = video();
        upload.answer(Reply.of(status, "{\"success\":false}"));
        assertThat(failure(() -> gateway.upload("k", "c-9", video)).kind()).isEqualTo(kind);
    }

    @Test
    void aMissingVideoIsRejectedWithoutCallingMeta() {
        Path missing = folder.resolve("no-esta.mp4");
        assertFailure(() -> gateway.upload("k", "c-9", missing), Kind.REJECTED, "No se encuentra el archivo " + missing);
        assertThat(upload.requests()).isEmpty();
    }

    @Test
    void ifTheUploadCannotBeSentNothingIsKnown() throws IOException {
        Path video = video();
        var offline = new HttpInstagramGateway(LocalHttpServer.UNREACHABLE, LocalHttpServer.UNREACHABLE, "v23.0", recorded.external());
        InstagramException e = failure(() -> offline.upload("k", "c-9", video));
        assertThat(e.kind()).isEqualTo(Kind.UNCERTAIN);
        assertThat(e.getMessage()).startsWith("No se pudo subir el vídeo a Meta: ");
    }

    @Test
    void anInterruptedUploadKeepsTheThreadInterrupted() throws IOException {
        Path video = video();
        Thread caller = Thread.currentThread();
        CountDownLatch done = new CountDownLatch(1);
        upload.answer(request -> {
            caller.interrupt(); // el que sube está esperando esta respuesta
            await(done);
            return Reply.ok("{}");
        });
        InstagramException e = failure(() -> gateway.upload("k", "c-9", video));
        boolean interrupted = Thread.interrupted();
        done.countDown();
        assertThat(interrupted).isTrue();
        assertThat(e.kind()).isEqualTo(Kind.UNCERTAIN);
        assertThat(e.getMessage()).isEqualTo("Subida a Meta interrumpida");
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ---------------------------------------------------------------- métricas

    private static final String ALL = "{\"data\":[{\"name\":\"views\",\"values\":[{\"value\":10}]},"
            + "{\"name\":\"reach\",\"total_value\":{\"value\":8}},{\"name\":\"saved\",\"values\":[{\"value\":0}]},"
            + "{\"name\":\"shares\",\"values\":[{\"value\":-1}]},{\"values\":[{\"value\":5}]}]}";

    @Test
    void readsEveryShapeOfMetricAndIgnoresWhatIsNotACount() {
        meta.answer(request -> request.path().endsWith("/insights")
                ? Reply.ok(ALL) : Reply.ok("{\"like_count\":1.5,\"comments_count\":4}"));
        assertThat(gateway.mediaInsights("CLAVE", "m 1")).isEqualTo(new InstagramMediaInsights(10L, 8L, null, 4L, 0L, null));
        assertThat(meta.requests()).hasSize(2);
        Request insights = meta.requests().getFirst();
        assertThat(insights.path()).isEqualTo("/v23.0/m+1/insights");
        assertThat(insights.query()).isEqualTo("locale=es_ES&metric=views%2Creach%2Csaved%2Cshares");
        assertThat(insights.header("Authorization")).isEqualTo("OAuth CLAVE");
        assertThat(insights.header("Accept")).isEqualTo("application/json");
        assertThat(meta.requests().get(1).params()).containsEntry("fields", "like_count,comments_count");
        assertThat(recorded.calls()).containsExactly("Instagram | insights | m 1", "Instagram | media_counters | m 1");
    }

    @Test
    void ifTheWholeRequestIsRejectedEachMetricIsAskedAlone() {
        meta.answer(request -> {
            String metric = request.params().getOrDefault("metric", "");
            if (metric.contains(",") || metric.equals("shares")) return Reply.of(400, "{\"error\":{\"code\":100}}");
            if (metric.isEmpty()) return Reply.of(400, "{\"error\":{\"code\":10}}");
            return Reply.ok("{\"data\":[{\"name\":\"" + metric + "\",\"values\":[{\"value\":3}]}]}");
        });
        assertThat(gateway.mediaInsights("k", "m-1")).isEqualTo(new InstagramMediaInsights(3L, 3L, null, null, 3L, null));
        assertThat(meta.requests()).extracting(r -> r.params().get("metric"))
                .containsExactly("views,reach,saved,shares", "views", "reach", "saved", "shares", null);
    }

    @Test
    void theCountersAloneAreEnough() {
        meta.answer(request -> request.path().endsWith("/insights")
                ? Reply.of(400, "{\"error\":{\"code\":10}}") : Reply.ok("{\"like_count\":2}"));
        assertThat(gateway.mediaInsights("k", "m-1")).isEqualTo(new InstagramMediaInsights(null, null, 2L, null, null, null));
    }

    @Test
    void withNothingAtAllTheFirstRejectionIsTheReason() {
        meta.answer(request -> {
            String metric = request.params().getOrDefault("metric", "");
            return Reply.of(400, "{\"error\":{\"code\":" + (metric.contains(",") ? 10 : 100) + "}}");
        });
        assertFailure(() -> gateway.mediaInsights("k", "m-1"), Kind.REJECTED, PERMISSIONS);
    }

    @Test
    void ifOnlyTheCountersAreRejectedThatIsTheReason() {
        meta.answer(request -> request.path().endsWith("/insights")
                ? Reply.ok("{\"data\":[]}") : Reply.of(400, "{\"error\":{\"code\":10}}"));
        assertFailure(() -> gateway.mediaInsights("k", "m-1"), Kind.REJECTED, PERMISSIONS);
    }

    @Test
    void anEmptyAnswerSaysThatThereAreNoMetrics() {
        meta.answer(Reply.ok("{}"));
        assertFailure(() -> gateway.mediaInsights("k", "m-1"), Kind.REJECTED, "Meta no devolvió ninguna métrica");
    }

    @ParameterizedTest
    @CsvSource({"401,INVALID_KEY", "500,UNCERTAIN"})
    void anErrorThatIsNotARejectionStopsAtOnce(int status, Kind kind) {
        meta.answer(Reply.of(status, "{}"));
        assertThat(failure(() -> gateway.mediaInsights("k", "m-1")).kind()).isEqualTo(kind);
        assertThat(meta.requests()).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"401,INVALID_KEY", "500,UNCERTAIN"})
    void anErrorThatIsNotARejectionAlsoStopsWhileAskingOneByOne(int status, Kind kind) {
        meta.answer(request -> request.params().getOrDefault("metric", "").contains(",")
                ? Reply.of(400, "{}") : Reply.of(status, "{}"));
        assertThat(failure(() -> gateway.mediaInsights("k", "m-1")).kind()).isEqualTo(kind);
        assertThat(meta.requests()).hasSize(2);
    }

    @ParameterizedTest
    @CsvSource({"401,INVALID_KEY", "500,UNCERTAIN"})
    void anErrorThatIsNotARejectionInTheCountersAlsoStops(int status, Kind kind) {
        meta.answer(request -> request.path().endsWith("/insights") ? Reply.ok(ALL) : Reply.of(status, "{}"));
        assertThat(failure(() -> gateway.mediaInsights("k", "m-1")).kind()).isEqualTo(kind);
    }
}
