package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.PublishRouteId;
import com.socialhub.publishing.application.PublishRoute.Outcome;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationFile;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.PublishJob;
import com.socialhub.publishing.domain.PubloraAccount;
import com.socialhub.publishing.domain.PubloraAccountRepository;
import com.socialhub.publishing.domain.PubloraConnectionInfo;
import com.socialhub.publishing.domain.PubloraException;
import com.socialhub.publishing.domain.PubloraGateway;
import com.socialhub.publishing.domain.PubloraListedPost;
import com.socialhub.publishing.domain.PubloraMedia;
import com.socialhub.publishing.domain.PubloraPostState;
import com.socialhub.publishing.domain.SecretStore;
import com.socialhub.settings.FixedMargin;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** La vía Publora sin Spring ni red: un Publora de mentira que anota lo que se le pide y responde lo que la prueba le dice. */
class PubloraRouteUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final long MB = 1024L * 1024;

    @TempDir Path folder;

    private final Secrets secrets = new Secrets();
    private final Accounts accounts = new Accounts();
    private final EngineHarness.InMemoryFiles files = new EngineHarness.InMemoryFiles();
    private final FakePublora publora = new FakePublora();
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private PubloraRoute route;

    @BeforeEach
    void setUp() {
        when(promotions.brandOf("promo")).thenReturn("brand");
        secrets.values.put("publora", "clave-1");
        accounts.byKey.put("brand|INSTAGRAM", new PubloraAccount(Platform.INSTAGRAM, "conn-ig", "Instagram de marca"));
        accounts.byKey.put("brand|TIKTOK", new PubloraAccount(Platform.TIKTOK, "conn-tt", "TikTok de marca"));
        route = new PubloraRoute(publora, secrets, accounts, files, promotions, FixedMargin.of(Duration.ofMinutes(30), Duration.ofMinutes(90)));
    }

    // ------------------------------------------------------------------ Réplicas

    static final class Secrets implements SecretStore {
        final Map<String, String> values = new HashMap<>();
        @Override public Optional<String> get(String name) { return Optional.ofNullable(values.get(name)); }
        @Override public void put(String name, String value) { values.put(name, value); }
        @Override public void delete(String name) { values.remove(name); }
    }

    static final class Accounts implements PubloraAccountRepository {
        final Map<String, PubloraAccount> byKey = new HashMap<>();
        @Override public List<PubloraAccount> accounts(String brandId) { return List.copyOf(byKey.values()); }
        @Override public Optional<PubloraAccount> account(String brandId, Platform platform) {
            return Optional.ofNullable(byKey.get(brandId + "|" + platform.name()));
        }
        @Override public void replace(String brandId, List<PubloraAccount> accounts) { throw new UnsupportedOperationException(); }
        @Override public boolean dismissed(String brandId) { return false; }
        @Override public void setDismissed(String brandId, boolean dismissed) { throw new UnsupportedOperationException(); }
    }

    record Scheduling(String key, String connectionId, String content, Map<String, Object> settings, List<PubloraMedia> media,
                      Instant at, String idempotencyKey) {}

    static final class FakePublora implements PubloraGateway {
        final List<Scheduling> scheduled = new ArrayList<>();
        final List<String> deleted = new ArrayList<>();
        final List<String> asked = new ArrayList<>();
        PubloraException failOnSchedule;
        PubloraException failOnPost;
        PubloraPostState state = new PubloraPostState("scheduled", null, null, null);

        @Override public List<PubloraConnectionInfo> connections(String key) { throw new UnsupportedOperationException(); }
        @Override public List<PubloraListedPost> list(String key, Instant from, Instant to) { throw new UnsupportedOperationException(); }

        @Override public String schedule(String key, String connectionId, String content, Map<String, Object> platformSettings,
                                         List<PubloraMedia> media, Instant at, String idempotencyKey) {
            if (failOnSchedule != null) throw failOnSchedule;
            scheduled.add(new Scheduling(key, connectionId, content, platformSettings, media, at, idempotencyKey));
            return "grupo-" + scheduled.size();
        }

        @Override public PubloraPostState post(String key, String postGroupId) {
            asked.add(key + "|" + postGroupId);
            if (failOnPost != null) throw failOnPost;
            return state;
        }

        @Override public void delete(String key, String postGroupId) { deleted.add(key + "|" + postGroupId); }
    }

    // ------------------------------------------------------------------ Apoyo

    private Publication publication(Platform platform, String type, String caption, String hashtags) {
        var local = NOW.plus(Duration.ofDays(2)).atZone(ZoneId.of("Europe/Madrid"));
        return Publication.builder().id("p1").promotionId("promo").platform(platform).type(type).title("Poema")
                .scheduledOn(LocalDate.from(local)).scheduledTime(LocalTime.from(local).withSecond(0).withNano(0))
                .status(PublicationStatus.SCHEDULED).caption(caption).hashtags(hashtags).build();
    }

    private Publication reel() { return publication(Platform.INSTAGRAM, "Reel", "Texto", "#a #b"); }

    private PublishJob job(int attempts, Instant createdAt, String externalId) {
        return new PublishJob("p1", PublishJob.Status.WORKING, 0, "Publora", null, List.of(), externalId, null, null, attempts, null,
                null, null, null, List.of(), createdAt, createdAt, 0);
    }

    private PublishJob job() { return job(1, NOW, null); }

    private Path file(String name, long size) throws IOException {
        Path path = folder.resolve(name);
        try (RandomAccessFile f = new RandomAccessFile(path.toFile(), "rw")) {
            f.setLength(size);
        }
        return path;
    }

    private void attach(Path... paths) {
        for (Path p : paths) files.add("p1", new PublicationFile(p.toString(), PublicationFile.Origin.SPEC, NOW));
    }

    private Outcome schedule(Publication p) { return route.schedule(p, job(), NOW); }

    private static Outcome.Failed failed(String reason) { return new Outcome.Failed(reason); }

    // ------------------------------------------------------------------ Datos fijos de la vía

    @Test
    void itIsTheSecondRouteAndKnownAsPublora() {
        assertThat(route.id()).isEqualTo(PublishRouteId.PUBLORA);
        assertThat(PubloraRoute.KEY).isEqualTo("publora");
        assertThat(PubloraRoute.MAX_IMAGE).isEqualTo(25 * MB);
        assertThat(PubloraRoute.MAX_VIDEO).isEqualTo(150 * MB);
    }

    @Test
    void itIsConfiguredOnlyWhileTheKeyIsSaved() {
        assertThat(route.configured()).isTrue();
        secrets.values.clear();
        assertThat(route.configured()).isFalse();
    }

    @Test
    void theLastMomentIsTheHourMinusTheMarginOfThePlatform() {
        Instant at = NOW.plus(Duration.ofDays(1));
        assertThat(route.lastMoment(at)).isEqualTo(at.minus(Duration.ofMinutes(30)));
        Publication instagram = reel();
        assertThat(route.lastMoment(instagram)).isEqualTo(instagram.scheduledAt().minus(Duration.ofMinutes(30)));
        Publication tiktok = publication(Platform.TIKTOK, "Video", "Texto", null);
        assertThat(route.lastMoment(tiktok)).isEqualTo(tiktok.scheduledAt().minus(Duration.ofMinutes(90)));
    }

    // ------------------------------------------------------------------ Programar: lo que la frena

    @Test
    void withoutAKeyItDoesNotEvenLook() {
        secrets.values.clear();
        assertThat(schedule(reel())).isEqualTo(failed("no configurada"));
        assertThat(publora.scheduled).isEmpty();
    }

    @Test
    void theBrandNeedsItsAccountForTheNetworkAndTheMessageNamesIt() throws IOException {
        attach(file("a.mp4", 10));
        accounts.byKey.remove("brand|INSTAGRAM");
        assertThat(schedule(reel())).isEqualTo(failed("la marca no tiene elegida su cuenta de Instagram en Publora"));
        accounts.byKey.remove("brand|TIKTOK");
        assertThat(schedule(publication(Platform.TIKTOK, "Video", "Texto", null)))
                .isEqualTo(failed("la marca no tiene elegida su cuenta de TikTok en Publora"));
        assertThat(publora.scheduled).isEmpty();
    }

    @Test
    void aPathThatIsNotAPathIsRefused() {
        files.add("p1", new PublicationFile("a\0b.mp4", PublicationFile.Origin.SPEC, NOW));
        assertThat(schedule(reel())).isEqualTo(failed("ruta no válida: a\0b.mp4"));
    }

    @Test
    void aFileThatIsNotThereMeansDriveMayNotBeSynced() {
        String missing = folder.resolve("falta.mp4").toString();
        files.add("p1", new PublicationFile(missing, PublicationFile.Origin.SPEC, NOW));
        assertThat(schedule(reel())).isEqualTo(failed("no se encuentra " + missing + " (¿Drive sin sincronizar?)"));
    }

    @Test
    void aFolderIsNotAFile() throws IOException {
        Path dir = Files.createDirectory(folder.resolve("carpeta.mp4"));
        attach(dir);
        assertThat(schedule(reel())).isEqualTo(failed("no se encuentra " + dir + " (¿Drive sin sincronizar?)"));
    }

    @Test
    void aFormatPubloraDoesNotAcceptIsRefusedByName() throws IOException {
        attach(file("animacion.gif", 10));
        assertThat(schedule(reel())).isEqualTo(failed("formato que Publora no admite: animacion.gif"));
        files.byPublication.clear();
        attach(file("sin-extension", 10));
        assertThat(schedule(reel())).isEqualTo(failed("formato que Publora no admite: sin-extension"));
    }

    @Test
    void anImageOverTwentyFiveMegabytesIsRefusedButExactlyThatMuchIsFine() throws IOException {
        attach(file("grande.png", 25 * MB + 1));
        assertThat(schedule(reel())).isEqualTo(failed("grande.png pasa del máximo de Publora (25 MB)"));
        files.byPublication.clear();
        attach(file("justa.png", 25 * MB));
        assertThat(schedule(reel())).isInstanceOf(Outcome.Scheduled.class);
    }

    @Test
    void aVideoHasItsOwnLimitOfOneHundredFiftyMegabytes() throws IOException {
        attach(file("largo.mov", 150 * MB + 1));
        assertThat(schedule(reel())).isEqualTo(failed("largo.mov pasa del máximo de Publora (150 MB)"));
        files.byPublication.clear();
        // Un vídeo de 26 MB cabe aunque una imagen de ese tamaño no
        attach(file("medio.mp4", 26 * MB));
        assertThat(schedule(reel())).isInstanceOf(Outcome.Scheduled.class);
        files.byPublication.clear();
        attach(file("justo.mp4", 150 * MB));
        assertThat(schedule(reel())).isInstanceOf(Outcome.Scheduled.class);
    }

    @Test
    void withoutFilesThereIsNothingToSchedule() {
        assertThat(schedule(reel())).isEqualTo(failed("no tiene archivos"));
    }

    @Test
    void aStoryTakesExactlyOneFileButOtherPiecesTakeSeveral() throws IOException {
        Publication story = publication(Platform.INSTAGRAM, "Historia", "no se usa", "#x");
        attach(file("a.jpg", 10), file("b.jpg", 10));
        assertThat(schedule(story)).isEqualTo(failed("una historia lleva un solo archivo en Publora"));
        assertThat(schedule(publication(Platform.INSTAGRAM, "Carrusel", "Texto", null))).isInstanceOf(Outcome.Scheduled.class);
        files.byPublication.clear();
        attach(file("c.jpg", 10));
        assertThat(schedule(story)).isInstanceOf(Outcome.Scheduled.class);
    }

    // ------------------------------------------------------------------ Programar: lo que se envía

    @Test
    void whenAllIsFineItSendsTheKeyAccountTextSettingsFilesAndHourAndReturnsTheGroup() throws IOException {
        Path photo = file("foto.JPG", 10);
        Path clip = file("clip.mp4", 10);
        attach(photo, clip);
        Publication p = reel();

        Outcome outcome = route.schedule(p, job(2, NOW, null), NOW);

        assertThat(outcome).isEqualTo(new Outcome.Scheduled("grupo-1", null));
        assertThat(publora.scheduled).hasSize(1);
        Scheduling sent = publora.scheduled.getFirst();
        assertThat(sent.key()).isEqualTo("clave-1");
        assertThat(sent.connectionId()).isEqualTo("conn-ig");
        assertThat(sent.content()).isEqualTo("Texto\n\n#a #b");
        assertThat(sent.settings()).isEqualTo(Map.of("instagram", Map.of("videoType", "REELS")));
        assertThat(sent.media()).containsExactly(new PubloraMedia(photo, "image/jpeg", false), new PubloraMedia(clip, "video/mp4", true));
        assertThat(sent.at()).isEqualTo(p.scheduledAt());
    }

    @Test
    void aTikTokPieceGoesToItsOwnAccountWithoutInstagramSettings() throws IOException {
        attach(file("a.mp4", 10));
        route.schedule(publication(Platform.TIKTOK, "Video", "Texto", null), job(), NOW);
        assertThat(publora.scheduled.getFirst().connectionId()).isEqualTo("conn-tt");
        assertThat(publora.scheduled.getFirst().settings()).isEmpty();
    }

    @Test
    void aStoryGoesAsStoriesWithItsTitleAsTheText() throws IOException {
        attach(file("a.png", 10));
        route.schedule(publication(Platform.INSTAGRAM, "Historia", "no se usa", "#x"), job(), NOW);
        assertThat(publora.scheduled.getFirst().content()).isEqualTo("Poema");
        assertThat(publora.scheduled.getFirst().settings()).isEqualTo(Map.of("instagram", Map.of("videoType", "STORIES")));
    }

    @Test
    void everyFormatPubloraAcceptsGoesWithItsContentTypeAndVideoFlag() throws IOException {
        Map<String, String> types = new java.util.LinkedHashMap<>();
        types.put("a.jpg", "image/jpeg");
        types.put("b.jpeg", "image/jpeg");
        types.put("c.png", "image/png");
        types.put("d.webp", "image/webp");
        types.put("e.mp4", "video/mp4");
        types.put("f.m4v", "video/mp4");
        types.put("g.mov", "video/quicktime");
        types.put("h.webm", "video/webm");
        for (var entry : types.entrySet()) {
            files.byPublication.clear();
            publora.scheduled.clear();
            Path path = file(entry.getKey(), 10);
            attach(path);
            assertThat(schedule(reel())).as(entry.getKey()).isInstanceOf(Outcome.Scheduled.class);
            assertThat(publora.scheduled.getFirst().media()).as(entry.getKey())
                    .containsExactly(new PubloraMedia(path, entry.getValue(), entry.getValue().startsWith("video/")));
        }
    }

    @Test
    void theSameRoundRetriesWithTheSameKeySoPubloraDoesNotDuplicate() throws IOException {
        attach(file("a.mp4", 10));
        Publication p = reel();
        route.schedule(p, job(1, NOW, null), NOW);
        route.schedule(p, job(1, NOW, null), NOW.plusSeconds(60));
        route.schedule(p, job(2, NOW, null), NOW);
        route.schedule(p, job(1, NOW.plusSeconds(1), null), NOW);

        List<String> keys = publora.scheduled.stream().map(Scheduling::idempotencyKey).toList();
        assertThat(keys.get(0)).isEqualTo(keys.get(1));
        assertThat(keys.get(2)).isNotEqualTo(keys.get(0));
        assertThat(keys.get(3)).isNotEqualTo(keys.get(0));
        assertThat(keys.get(0)).matches("[0-9a-f]{8}-[0-9a-f]{4}-3[0-9a-f]{3}-[0-9a-f]{4}-[0-9a-f]{12}");
    }

    @Test
    void whenPubloraRefusesItsReasonIsTheOutcome() throws IOException {
        attach(file("a.mp4", 10));
        publora.failOnSchedule = new PubloraException("Plan agotado");
        assertThat(schedule(reel())).isEqualTo(failed("Plan agotado"));
    }

    // ------------------------------------------------------------------ Texto y ajustes

    @Test
    void theTextIsTheCaptionAndTheHashtagsSeparatedByABlankLineWithoutSpacesAround() {
        assertThat(PubloraRoute.content(publication(Platform.INSTAGRAM, "Reel", "  Texto  ", "  #a  "), QualityChecker.Kind.REEL))
                .isEqualTo("Texto\n\n#a");
        assertThat(PubloraRoute.content(publication(Platform.INSTAGRAM, "Reel", "Texto", null), QualityChecker.Kind.REEL)).isEqualTo("Texto");
        assertThat(PubloraRoute.content(publication(Platform.INSTAGRAM, "Reel", "Texto", "   "), QualityChecker.Kind.REEL)).isEqualTo("Texto");
        assertThat(PubloraRoute.content(publication(Platform.INSTAGRAM, "Reel", null, "#a"), QualityChecker.Kind.REEL)).isEqualTo("#a");
        assertThat(PubloraRoute.content(publication(Platform.INSTAGRAM, "Reel", "   ", "#a"), QualityChecker.Kind.REEL)).isEqualTo("#a");
        assertThat(PubloraRoute.content(publication(Platform.INSTAGRAM, "Reel", null, null), QualityChecker.Kind.REEL)).isEmpty();
        assertThat(PubloraRoute.content(publication(Platform.INSTAGRAM, "Historia", "Texto", "#a"), QualityChecker.Kind.STORY)).isEqualTo("Poema");
    }

    @Test
    void onlyInstagramGetsSettingsAndTheyDependOnTheKindOfPiece() {
        assertThat(PubloraRoute.settings(Platform.INSTAGRAM, QualityChecker.Kind.STORY))
                .isEqualTo(Map.of("instagram", Map.of("videoType", "STORIES")));
        for (QualityChecker.Kind kind : List.of(QualityChecker.Kind.REEL, QualityChecker.Kind.POST, QualityChecker.Kind.CAROUSEL, QualityChecker.Kind.VIDEO)) {
            assertThat(PubloraRoute.settings(Platform.INSTAGRAM, kind)).isEqualTo(Map.of("instagram", Map.of("videoType", "REELS")));
        }
        assertThat(PubloraRoute.settings(Platform.TIKTOK, QualityChecker.Kind.STORY)).isEmpty();
        assertThat(PubloraRoute.label(Platform.INSTAGRAM)).isEqualTo("Instagram");
        assertThat(PubloraRoute.label(Platform.TIKTOK)).isEqualTo("TikTok");
    }

    // ------------------------------------------------------------------ Comprobar

    private Optional<Outcome> check(String externalId) { return route.check(reel(), job(1, NOW, externalId), NOW); }

    @Test
    void withoutAKeyOrAnIdentifierThereIsNothingToAsk() {
        assertThat(check(null)).isEmpty();
        secrets.values.clear();
        assertThat(check("g-1")).isEmpty();
        assertThat(publora.asked).isEmpty();
    }

    @Test
    void itAsksPubloraForTheGroupWithTheKey() {
        check("g-1");
        assertThat(publora.asked).containsExactly("clave-1|g-1");
    }

    @Test
    void publishedWithAnIdentifierOrALinkIsConfirmedWithBoth() {
        publora.state = new PubloraPostState("published", "ig-9", "https://ig/p/9", null);
        assertThat(check("g-1")).contains(new Outcome.Published("ig-9", "https://ig/p/9"));
        publora.state = new PubloraPostState("PUBLISHED", "ig-9", null, null);
        assertThat(check("g-1")).contains(new Outcome.Published("ig-9", null));
        publora.state = new PubloraPostState("Published", null, "https://ig/p/9", null);
        assertThat(check("g-1")).contains(new Outcome.Published(null, "https://ig/p/9"));
    }

    @Test
    void publishedWithoutIdentifierNorLinkIsNotYetConfirmed() {
        publora.state = new PubloraPostState("published", null, null, null);
        assertThat(check("g-1")).contains(new Outcome.NotYet("publicada sin enlace todavía"));
    }

    @Test
    void failedOrPartiallyPublishedIsAFailureWithPubloraSReasonWhenThereIsOne() {
        publora.state = new PubloraPostState("failed", null, null, "Token caducado");
        assertThat(check("g-1")).contains(failed("Publora no pudo publicarla: Token caducado"));
        publora.state = new PubloraPostState("partially_published", null, null, null);
        assertThat(check("g-1")).contains(failed("Publora no pudo publicarla"));
        publora.state = new PubloraPostState("FAILED", null, null, null);
        assertThat(check("g-1")).contains(failed("Publora no pudo publicarla"));
    }

    @Test
    void aDraftMeansItWasNeverScheduled() {
        publora.state = new PubloraPostState("draft", null, null, null);
        assertThat(check("g-1")).contains(failed("en Publora quedó como borrador"));
    }

    @Test
    void anyOtherStateIsNotYetWithItsName() {
        publora.state = new PubloraPostState("scheduled", null, null, null);
        assertThat(check("g-1")).contains(new Outcome.NotYet("Publora: scheduled"));
    }

    @Test
    void ifPubloraCannotBeReachedItIsNotYetWithTheMessage() {
        publora.failOnPost = new PubloraException("sin red");
        assertThat(check("g-1")).contains(new Outcome.NotYet("sin red"));
    }

    // ------------------------------------------------------------------ Quitar de Publora

    @Test
    void unschedulingDeletesTheGroupOnlyWhenThereIsAKeyAndAnIdentifier() {
        assertThat(route.unschedule(reel(), job(1, NOW, null))).isFalse();
        secrets.values.clear();
        assertThat(route.unschedule(reel(), job(1, NOW, "g-1"))).isFalse();
        assertThat(publora.deleted).isEmpty();

        secrets.values.put("publora", "clave-2");
        assertThat(route.unschedule(reel(), job(1, NOW, "g-1"))).isTrue();
        assertThat(publora.deleted).containsExactly("clave-2|g-1");
    }
}
