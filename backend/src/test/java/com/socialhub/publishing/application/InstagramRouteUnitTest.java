package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiOrders;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.PublishRouteId;
import com.socialhub.publishing.application.PublishRoute.Outcome;
import com.socialhub.publishing.domain.InstagramAccount;
import com.socialhub.publishing.domain.InstagramAccountInfo;
import com.socialhub.publishing.domain.InstagramAccountRepository;
import com.socialhub.publishing.domain.InstagramAudio;
import com.socialhub.publishing.domain.InstagramContainer;
import com.socialhub.publishing.domain.InstagramContainerState;
import com.socialhub.publishing.domain.InstagramException;
import com.socialhub.publishing.domain.InstagramGateway;
import com.socialhub.publishing.domain.InstagramIdentity;
import com.socialhub.publishing.domain.InstagramMediaInsights;
import com.socialhub.publishing.domain.InstagramQuota;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.PublicMediaHost;
import com.socialhub.publishing.domain.PublicMediaItem;
import com.socialhub.publishing.domain.PublicMediaRepository;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationFile;
import com.socialhub.publishing.domain.PublicationSound;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.PublishJob;
import com.socialhub.settings.FixedMargin;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.IntFunction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** La API oficial de Instagram sin Spring ni red: un Meta de mentira que anota lo que se le pide y responde lo que la prueba le dice. */
class InstagramRouteUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
    private static final String GOAL = "Busca en Google Drive, dentro de la carpeta «publico», cada archivo de inputs.files y devuelve su id de Drive.";

    @TempDir Path folder;

    private final InstagramCredentials credentials = mock(InstagramCredentials.class);
    private final FakeInstagram meta = new FakeInstagram();
    private final Accounts accounts = new Accounts();
    private final EngineHarness.InMemoryFiles files = new EngineHarness.InMemoryFiles();
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final FakeHost host = new FakeHost();
    private final FakePublicMedia publicMedia = new FakePublicMedia();
    private final AiOrders orders = mock(AiOrders.class);
    private InstagramRoute route;

    @BeforeEach
    void setUp() {
        when(credentials.activeToken()).thenReturn(Optional.of("clave"));
        when(promotions.brandOf("promo")).thenReturn("brand");
        when(promotions.brandOrdersFolder("brand")).thenReturn(Optional.of("/pedidos"));
        when(orders.submitInternal(anyString(), any(), anyString(), anyString(), anyList())).thenReturn("task-1");
        accounts.account = Optional.of(new InstagramAccount("ig-1", "litoques"));
        route = route(0);
    }

    @AfterEach
    void cleanTransaction() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clear();
        Thread.interrupted();
    }

    private InstagramRoute route(long pollMillis) {
        return new InstagramRoute(credentials, meta, accounts, files, promotions, host, publicMedia, orders,
                FixedMargin.of(Duration.ofMinutes(30)), pollMillis, 3);
    }

    // ------------------------------------------------------------------ Réplicas

    static final class Accounts implements InstagramAccountRepository {
        Optional<InstagramAccount> account = Optional.empty();
        @Override public Optional<InstagramAccount> account(String brandId) { return account; }
        @Override public void save(String brandId, InstagramAccount account) { throw new UnsupportedOperationException(); }
        @Override public void delete(String brandId) { throw new UnsupportedOperationException(); }
    }

    static final class FakeInstagram implements InstagramGateway {
        final List<Map<String, String>> containers = new ArrayList<>();
        final List<String> uploads = new ArrayList<>();
        final List<String> published = new ArrayList<>();
        InstagramException failAccount;
        InstagramQuota quota = new InstagramQuota(0, 25);
        IntFunction<RuntimeException> createFailure = n -> null;
        int createCalls;
        Function<String, InstagramContainer> states = id -> new InstagramContainer(InstagramContainerState.FINISHED, null);
        RuntimeException failPublish;
        String permalink = "https://instagram.com/p/1";
        InstagramException failPermalink;
        List<InstagramAudio> music = List.of();
        InstagramException failMusic;
        final List<String> musicQueries = new ArrayList<>();

        @Override public InstagramIdentity me(String key) { throw new UnsupportedOperationException(); }

        @Override public InstagramAccountInfo account(String key, String igUserId) {
            if (failAccount != null) throw failAccount;
            return null;
        }

        @Override public InstagramQuota publishingLimit(String key, String igUserId) { return quota; }

        @Override public String createContainer(String key, String igUserId, Map<String, String> params) {
            int n = containers.size() + 1;
            RuntimeException failure = createFailure.apply(++createCalls);
            if (failure != null) throw failure;
            containers.add(new LinkedHashMap<>(params));
            return "c-" + n;
        }

        @Override public void upload(String key, String containerId, Path file) { uploads.add(containerId + "|" + file.getFileName()); }

        @Override public InstagramContainer container(String key, String containerId) { return states.apply(containerId); }

        @Override public List<InstagramAudio> searchMusic(String key, String igUserId, String query) {
            musicQueries.add(query);
            if (failMusic != null) throw failMusic;
            return music;
        }

        @Override public String publish(String key, String igUserId, String containerId) {
            if (failPublish != null) throw failPublish;
            published.add(containerId);
            return "media-1";
        }

        @Override public String permalink(String key, String mediaId) {
            if (failPermalink != null) throw failPermalink;
            return permalink;
        }

        @Override public InstagramMediaInsights mediaInsights(String key, String mediaId) { throw new UnsupportedOperationException(); }
    }

    static final class FakeHost implements PublicMediaHost {
        boolean available = true;
        final List<String> staged = new ArrayList<>();
        final List<List<String>> released = new ArrayList<>();
        int stageCalls;
        int emptyFromCall = Integer.MAX_VALUE;
        RuntimeException failStage;
        Map<String, String> problems = new HashMap<>();

        @Override public boolean available(String ordersFolder) { return available; }

        @Override public Optional<String> stage(String ordersFolder, Path image) {
            stageCalls++;
            if (failStage != null && stageCalls >= emptyFromCall) throw failStage;
            if (stageCalls >= emptyFromCall) return Optional.empty();
            String name = "pub-" + stageCalls + ".jpg";
            staged.add(name);
            return Optional.of(name);
        }

        @Override public void release(String ordersFolder, Collection<String> names) { released.add(List.copyOf(names)); }

        @Override public Optional<String> problem(URI url) { return Optional.ofNullable(problems.get(url.toString())); }
    }

    static final class FakePublicMedia implements PublicMediaRepository {
        final Map<String, List<PublicMediaItem>> items = new HashMap<>();
        final List<String> deleted = new ArrayList<>();
        RuntimeException failReplace;

        @Override public void replace(String publicationId, List<PublicMediaItem> newItems) {
            if (failReplace != null) throw failReplace;
            items.put(publicationId, List.copyOf(newItems));
        }

        @Override public List<PublicMediaItem> items(String publicationId) { return items.getOrDefault(publicationId, List.of()); }
        @Override public Optional<PublicMediaItem> byFileName(String fileName) { throw new UnsupportedOperationException(); }
        @Override public void setUrl(String publicationId, String fileName, String url) { throw new UnsupportedOperationException(); }
        @Override public void delete(String publicationId) { deleted.add(publicationId); items.remove(publicationId); }
    }

    // ------------------------------------------------------------------ Apoyo

    private Publication pub(String type, @org.jspecify.annotations.Nullable String caption, @org.jspecify.annotations.Nullable String hashtags,
                            @org.jspecify.annotations.Nullable PublicationSound sound, Platform platform, Duration in) {
        var local = NOW.plus(in).atZone(MADRID);
        return Publication.builder().id("p1").promotionId("promo").platform(platform).type(type).title("Poema")
                .scheduledOn(LocalDate.from(local)).scheduledTime(LocalTime.from(local).withSecond(0).withNano(0))
                .status(PublicationStatus.SCHEDULED).caption(caption).hashtags(hashtags).sound(sound).build();
    }

    private Publication pub(String type) { return pub(type, "Texto", "#a", null, Platform.INSTAGRAM, Duration.ofDays(3)); }

    private Path file(String name) throws IOException { return Files.writeString(folder.resolve(name), "x"); }

    private Path attach(String name) throws IOException {
        Path path = file(name);
        files.add("p1", new PublicationFile(path.toString(), PublicationFile.Origin.SPEC, NOW));
        return path;
    }

    private void link(Path image, String url) {
        List<PublicMediaItem> now = new ArrayList<>(publicMedia.items("p1"));
        now.add(new PublicMediaItem("p1", image.toString(), "pub-" + (now.size() + 1) + ".jpg", url));
        publicMedia.items.put("p1", now);
    }

    private PublishJob job() {
        return new PublishJob("p1", PublishJob.Status.WORKING, 0, "API oficial", null, List.of(), null, null, null, 1, null, null, null,
                null, List.of(), NOW, NOW, 0);
    }

    private PublishJob jobWith(String externalId) {
        return new PublishJob("p1", PublishJob.Status.CHECKING, 0, "API oficial", null, List.of(), externalId, null, null, 1, null, null,
                null, null, List.of(), NOW, NOW, 0);
    }

    private Outcome preflight(Publication p) { return route.preflight(p, job(), NOW); }

    private Outcome schedule(Publication p) { return route.schedule(p, job(), NOW); }

    private Outcome publish(Publication p) { return route.publish(p, job(), NOW); }

    private static Outcome.Failed failed(String reason) { return new Outcome.Failed(reason); }

    private static InstagramContainer state(InstagramContainerState s) { return new InstagramContainer(s, null); }

    private Map<String, String> params(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put(pairs[i], pairs[i + 1]);
        return map;
    }

    private static InstagramException rejected(String msg) { return new InstagramException(InstagramException.Kind.REJECTED, msg); }

    // ------------------------------------------------------------------ Datos fijos

    @Test
    void itIsTheOfficialRouteForInstagramThatPublishesItselfAtTheHour() {
        assertThat(route.id()).isEqualTo(PublishRouteId.OFFICIAL);
        assertThat(route.publishesAtTime()).isTrue();
        assertThat(route.applies(pub("Reel"))).isTrue();
        assertThat(route.applies(pub("Reel", "T", null, null, Platform.TIKTOK, Duration.ofDays(3)))).isFalse();
        assertThat(InstagramRoute.KEY).isEqualTo("instagram-api");
        assertThat(InstagramRoute.MAX_CAROUSEL).isEqualTo(20);
    }

    @Test
    void itIsConfiguredWhileThereIsAnActiveToken() {
        assertThat(route.configured()).isTrue();
        when(credentials.activeToken()).thenReturn(Optional.empty());
        assertThat(route.configured()).isFalse();
    }

    @Test
    void theCutoffIsTheHandoverMomentOfPublerAndTheLastMomentDependsOnNeedingPublicImages() throws IOException {
        Publication reel = pub("Reel");
        Instant at = reel.scheduledAt();
        assertThat(route.cutoff(reel)).isEqualTo(InstagramRoute.cutoff(at)).isEqualTo(PublerRoute.handoverBy(at));
        assertThat(route.lastMoment(at)).isEqualTo(at.minus(Duration.ofMinutes(30)));
        // Sin imágenes que subir: la hora menos el margen
        assertThat(route.lastMoment(reel)).isEqualTo(at.minus(Duration.ofMinutes(30)));
        // Un reel con portada tampoco manda la imagen
        attach("portada.jpg");
        assertThat(route.lastMoment(reel)).isEqualTo(at.minus(Duration.ofMinutes(30)));
        // Con imágenes que Meta descarga de una URL pública, el corte previo
        assertThat(route.lastMoment(pub("Post"))).isEqualTo(route.cutoff(pub("Post"))).isBefore(at.minus(Duration.ofHours(1)));
        assertThat(route.lastMoment(pub("Historia"))).isEqualTo(route.cutoff(pub("Historia")));
        assertThat(route.lastMoment(pub("Carrusel"))).isEqualTo(route.cutoff(pub("Carrusel")));
    }

    @Test
    void aPieceWithOnlyVideosOrFromAnotherNetworkDoesNotNeedPublicImages() throws IOException {
        attach("a.mp4");
        Publication story = pub("Historia");
        assertThat(route.lastMoment(story)).isEqualTo(story.scheduledAt().minus(Duration.ofMinutes(30)));
        Publication tiktok = pub("Post", "T", null, null, Platform.TIKTOK, Duration.ofDays(3));
        files.byPublication.clear();
        attach("b.jpg");
        assertThat(route.lastMoment(tiktok)).isEqualTo(tiktok.scheduledAt().minus(Duration.ofMinutes(30)));
    }

    // ------------------------------------------------------------------ Lo básico: clave, cuenta, archivos y Meta

    @Test
    void withoutAKeyOrAnAccountNothingIsChecked() throws IOException {
        attach("a.mp4");
        when(credentials.activeToken()).thenReturn(Optional.empty());
        assertThat(preflight(pub("Reel"))).isEqualTo(failed("no configurada"));
        when(credentials.activeToken()).thenReturn(Optional.of("clave"));
        accounts.account = Optional.empty();
        assertThat(preflight(pub("Reel"))).isEqualTo(failed("la marca no tiene su «Cuenta de Instagram (API oficial)»"));
        assertThat(schedule(pub("Reel"))).isEqualTo(failed("la marca no tiene su «Cuenta de Instagram (API oficial)»"));
        assertThat(meta.containers).isEmpty();
    }

    @Test
    void theFilesAreCheckedBeforeAskingMeta() throws IOException {
        assertThat(preflight(pub("Reel"))).isEqualTo(failed("no tiene archivos"));
        files.add("p1", new PublicationFile("a\0b.mp4", PublicationFile.Origin.SPEC, NOW));
        assertThat(preflight(pub("Reel"))).isEqualTo(failed("ruta no válida: a\0b.mp4"));
        files.byPublication.clear();
        String missing = folder.resolve("falta.mp4").toString();
        files.add("p1", new PublicationFile(missing, PublicationFile.Origin.SPEC, NOW));
        assertThat(preflight(pub("Reel"))).isEqualTo(failed("no se encuentra " + missing + " (¿Drive sin sincronizar?)"));
        files.byPublication.clear();
        attach("animacion.gif");
        assertThat(preflight(pub("Reel"))).isEqualTo(failed("formato que la API de Instagram no admite: animacion.gif"));
    }

    @Test
    void aReelTakesExactlyOneVideoAndTheCoverImageIsIgnored() throws IOException {
        attach("portada.png");
        assertThat(preflight(pub("Reel"))).isEqualTo(failed("no tiene archivos"));
        attach("a.mp4");
        assertThat(preflight(pub("Reel"))).isEqualTo(new Outcome.Scheduled(null, null));
        attach("b.mov");
        assertThat(preflight(pub("Reel"))).isEqualTo(failed("un reel lleva un solo vídeo"));
        assertThat(preflight(pub("Video"))).isEqualTo(failed("un reel lleva un solo vídeo"));
    }

    @Test
    void aCarouselTakesFromTwoToTwentyFiles() throws IOException {
        attach("a.mp4");
        assertThat(preflight(pub("Carrusel"))).isEqualTo(failed("un carrusel lleva de 2 a 20 archivos y tiene 1"));
        attach("b.m4v");
        assertThat(preflight(pub("Carrusel"))).isEqualTo(new Outcome.Scheduled(null, null));
        for (int i = 3; i <= 20; i++) attach("v" + i + ".mp4");
        assertThat(preflight(pub("Carrusel"))).isEqualTo(new Outcome.Scheduled(null, null));
        attach("v21.mp4");
        assertThat(preflight(pub("Carrusel"))).isEqualTo(failed("un carrusel lleva de 2 a 20 archivos y tiene 21"));
    }

    @Test
    void aStoryAndAnyOtherPieceTakeASingleFile() throws IOException {
        attach("a.mp4");
        attach("b.mp4");
        assertThat(preflight(pub("Historia"))).isEqualTo(failed("una historia lleva un solo archivo"));
        assertThat(preflight(pub("Foto"))).isEqualTo(failed("una publicación sin carrusel lleva un solo archivo"));
        files.byPublication.clear();
        attach("c.mp4");
        assertThat(preflight(pub("Historia"))).isEqualTo(new Outcome.Scheduled(null, null));
        assertThat(preflight(pub("Foto"))).isEqualTo(new Outcome.Scheduled(null, null));
    }

    @Test
    void ifMetaDoesNotRecognizeTheAccountItsMessageIsTheFailure() throws IOException {
        attach("a.mp4");
        meta.failAccount = new InstagramException(InstagramException.Kind.INVALID_KEY, "Clave caducada");
        assertThat(preflight(pub("Reel"))).isEqualTo(failed("Clave caducada"));
    }

    // ------------------------------------------------------------------ Corte previo: enlaces públicos

    @Test
    void atTheCutoffEveryImageNeedsItsCheckedPublicLink() throws IOException {
        Path image = attach("a.jpg");
        assertThat(preflight(pub("Foto"))).isEqualTo(failed("falta el enlace público de a.jpg"));
        link(image, null);
        assertThat(preflight(pub("Foto"))).isEqualTo(failed("falta el enlace público de a.jpg"));
        publicMedia.items.clear();
        link(image, "ht tp://mal enlace");
        assertThat(preflight(pub("Foto"))).isEqualTo(failed("enlace público no válido de a.jpg"));
        publicMedia.items.clear();
        link(image, "https://drive/a.jpg");
        host.problems.put("https://drive/a.jpg", "no es público");
        assertThat(preflight(pub("Foto"))).isEqualTo(failed("a.jpg: no es público"));
        host.problems.clear();
        assertThat(preflight(pub("Foto"))).isEqualTo(new Outcome.Scheduled(null, null));
    }

    @Test
    void aLinkForAnotherFileDoesNotCountAndVideosNeedNoLink() throws IOException {
        Path image = attach("a.jpg");
        Path other = file("otra.jpg");
        link(other, "https://drive/otra.jpg");
        assertThat(preflight(pub("Foto"))).isEqualTo(failed("falta el enlace público de a.jpg"));
        link(image, "https://drive/a.jpg");
        assertThat(preflight(pub("Foto"))).isEqualTo(new Outcome.Scheduled(null, null));
    }

    // ------------------------------------------------------------------ Programar

    @Test
    void schedulingPiecesWithoutImagesOnlyChecksThatItCanBeDone() throws IOException {
        attach("a.mp4");
        assertThat(schedule(pub("Reel"))).isEqualTo(new Outcome.Scheduled(null, null));
        verifyNoInteractions(orders);
        assertThat(host.staged).isEmpty();
    }

    @Test
    void withoutAKeyThereIsNothingToSchedule() throws IOException {
        attach("a.jpg");
        when(credentials.activeToken()).thenReturn(Optional.empty());
        assertThat(schedule(pub("Foto"))).isEqualTo(failed("no configurada"));
    }

    @Test
    void theImagesNeedThePublicFolderOfTheBrand() throws IOException {
        attach("a.jpg");
        when(promotions.brandOrdersFolder("brand")).thenReturn(Optional.empty());
        String expected = "las imágenes necesitan la carpeta pública «publico» de Drive y no está disponible";
        assertThat(schedule(pub("Foto"))).isEqualTo(failed(expected));
        when(promotions.brandOrdersFolder("brand")).thenReturn(Optional.of("/pedidos"));
        host.available = false;
        assertThat(schedule(pub("Foto"))).isEqualTo(failed(expected));
        assertThat(host.staged).isEmpty();
    }

    @Test
    void ifNoClaudePassCanGiveTheLinksBeforeTheCutoffItIsNotEvenAsked() throws IOException {
        attach("a.jpg");
        assertThat(schedule(pub("Foto", "T", null, null, Platform.INSTAGRAM, Duration.ofHours(2))))
                .isEqualTo(failed("ninguna pasada de Claude llega a dar los enlaces públicos antes del corte"));
        assertThat(host.staged).isEmpty();
        verifyNoInteractions(orders);
    }

    @Test
    void schedulingImagesLeavesThemInThePublicFolderAndOrdersTheirLinksFromClaude() throws IOException {
        Path a = attach("a.jpg");
        Path b = attach("b.png");
        publicMedia.items.put("p1", List.of(new PublicMediaItem("p1", "vieja", "vieja.jpg", null)));

        Outcome outcome = schedule(pub("Carrusel"));

        assertThat(outcome).isEqualTo(new Outcome.Pending("task-1"));
        // Antes de dejar nada, se limpia lo que hubiera de una vuelta anterior
        assertThat(host.released.getFirst()).containsExactly("vieja.jpg");
        assertThat(publicMedia.deleted).containsExactly("p1");
        assertThat(publicMedia.items("p1")).containsExactly(new PublicMediaItem("p1", a.toString(), "pub-1.jpg", null),
                new PublicMediaItem("p1", b.toString(), "pub-2.jpg", null));
        verify(orders).submitInternal("promo", AiRequestType.PUBLIC_LINK, "Enlaces públicos: Poema", GOAL, List.of("pub-1.jpg", "pub-2.jpg"));
    }

    @Test
    void onlyTheImagesOfACarouselAreStagedNotItsVideos() throws IOException {
        attach("a.jpg");
        attach("b.mp4");
        schedule(pub("Carrusel"));
        assertThat(host.staged).containsExactly("pub-1.jpg");
    }

    @Test
    void ifThereIsNowhereToLeaveAnImageEverythingLeftBeforeIsReleased() throws IOException {
        attach("a.jpg");
        attach("b.jpg");
        host.emptyFromCall = 2;
        assertThat(schedule(pub("Carrusel"))).isEqualTo(failed("no hay dónde dejar las imágenes públicas"));
        assertThat(host.released).containsExactly(List.of("pub-1.jpg"));
        verifyNoInteractions(orders);
    }

    @Test
    void ifTheHostRefusesAnImageItsReasonIsTheFailureAndTheRestIsReleased() throws IOException {
        attach("a.jpg");
        attach("b.jpg");
        host.emptyFromCall = 2;
        host.failStage = new IllegalArgumentException("imagen demasiado grande");
        assertThat(schedule(pub("Carrusel"))).isEqualTo(failed("imagen demasiado grande"));
        assertThat(host.released).containsExactly(List.of("pub-1.jpg"));
    }

    @Test
    void ifSavingTheStagedImagesOrOrderingTheLinksFailsEverythingIsReleasedAndTheErrorGoesUp() throws IOException {
        attach("a.jpg");
        publicMedia.failReplace = new IllegalStateException("base de datos caída");
        assertThatThrownBy(() -> schedule(pub("Foto"))).isInstanceOf(IllegalStateException.class).hasMessage("base de datos caída");
        assertThat(host.released).containsExactly(List.of("pub-1.jpg"));
        verifyNoInteractions(orders);

        host.released.clear();
        host.stageCalls = 0;
        publicMedia.failReplace = null;
        when(orders.submitInternal(anyString(), any(), anyString(), anyString(), anyList())).thenThrow(new IllegalStateException("sin cola"));
        assertThatThrownBy(() -> schedule(pub("Foto"))).isInstanceOf(IllegalStateException.class).hasMessage("sin cola");
        assertThat(host.released).containsExactly(List.of("pub-1.jpg"));
    }

    @Test
    void ifTheTransactionIsRolledBackWhatWasLeftInThePublicFolderIsReleased() throws IOException {
        attach("a.jpg");
        attach("b.jpg");
        TransactionSynchronizationManager.initSynchronization();
        schedule(pub("Carrusel"));
        host.released.clear();
        var synchronizations = TransactionSynchronizationManager.getSynchronizations();
        assertThat(synchronizations).hasSize(1);

        synchronizations.getFirst().afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        assertThat(host.released).isEmpty();
        synchronizations.getFirst().afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        assertThat(host.released).containsExactly(List.of("pub-1.jpg", "pub-2.jpg"));
    }

    @Test
    void withoutATransactionNothingIsRegistered() throws IOException {
        attach("a.jpg");
        schedule(pub("Foto"));
        assertThat(TransactionSynchronizationManager.isSynchronizationActive()).isFalse();
    }

    // ------------------------------------------------------------------ Limpiar

    @Test
    void cleaningReleasesTheImagesOfThePublicFolderAndForgetsThem() {
        publicMedia.items.put("p1", List.of(new PublicMediaItem("p1", "x", "a.jpg", null), new PublicMediaItem("p1", "y", "b.jpg", "u")));
        route.cleanup(pub("Foto"));
        assertThat(host.released).containsExactly(List.of("a.jpg", "b.jpg"));
        assertThat(publicMedia.deleted).containsExactly("p1");
    }

    @Test
    void cleaningWithNothingLeftDoesNothingAndWithoutAFolderStillForgets() {
        route.cleanup(pub("Foto"));
        assertThat(host.released).isEmpty();
        assertThat(publicMedia.deleted).isEmpty();
        publicMedia.items.put("p1", List.of(new PublicMediaItem("p1", "x", "a.jpg", null)));
        when(promotions.brandOrdersFolder("brand")).thenReturn(Optional.empty());
        route.cleanup(pub("Foto"));
        assertThat(host.released).isEmpty();
        assertThat(publicMedia.deleted).containsExactly("p1");
    }

    @Test
    void unschedulingCleansUpAndSaysItIsDone() {
        publicMedia.items.put("p1", List.of(new PublicMediaItem("p1", "x", "a.jpg", null)));
        assertThat(route.unschedule(pub("Foto"), job())).isTrue();
        assertThat(host.released).containsExactly(List.of("a.jpg"));
    }

    // ------------------------------------------------------------------ Publicar: lo que frena

    @Test
    void publishingNeedsTheKeyAndTheAccountToStillBeThere() throws IOException {
        attach("a.mp4");
        when(credentials.activeToken()).thenReturn(Optional.empty());
        assertThat(publish(pub("Reel"))).isEqualTo(failed("la clave de la API de Instagram ya no está"));
        when(credentials.activeToken()).thenReturn(Optional.of("clave"));
        accounts.account = Optional.empty();
        assertThat(publish(pub("Reel"))).isEqualTo(failed("la marca ya no tiene su cuenta de Instagram (API oficial)"));
        assertThat(meta.containers).isEmpty();
    }

    @Test
    void aProblemWithTheFilesStopsBeforeAnythingIsSentToMeta() throws IOException {
        assertThat(publish(pub("Reel"))).isEqualTo(failed("no tiene archivos"));
        assertThat(meta.containers).isEmpty();
    }

    @Test
    void theDailyLimitStopsItWithTheCountOfWhatWasUsed() throws IOException {
        attach("a.mp4");
        meta.quota = new InstagramQuota(25, 25);
        assertThat(publish(pub("Reel"))).isEqualTo(failed("límite de publicaciones por la API agotado (25 de 25 en 24 h)"));
        meta.quota = new InstagramQuota(26, 25);
        assertThat(publish(pub("Reel"))).isEqualTo(failed("límite de publicaciones por la API agotado (26 de 25 en 24 h)"));
        meta.quota = new InstagramQuota(24, 25);
        assertThat(publish(pub("Reel"))).isInstanceOf(Outcome.Published.class);
    }

    // ------------------------------------------------------------------ Publicar: cada tipo de pieza

    @Test
    void aReelIsUploadedResumablyWithItsTextAndPublishedWithItsLink() throws IOException {
        Path video = attach("a.mp4");

        Outcome outcome = publish(pub("Reel"));

        assertThat(outcome).isEqualTo(new Outcome.Published("media-1", "https://instagram.com/p/1", null));
        assertThat(meta.containers).containsExactly(params("caption", "Texto\n\n#a", "media_type", "REELS", "upload_type", "resumable"));
        assertThat(meta.uploads).containsExactly("c-1|" + video.getFileName());
        assertThat(meta.published).containsExactly("c-1");
    }

    @Test
    void theTextGoesWithoutBlankPartsAndAStoryGoesWithoutText() throws IOException {
        attach("a.mp4");
        publish(pub("Reel", "  Texto  ", null, null, Platform.INSTAGRAM, Duration.ofDays(3)));
        publish(pub("Reel", null, "  #a  ", null, Platform.INSTAGRAM, Duration.ofDays(3)));
        publish(pub("Reel", "   ", "   ", null, Platform.INSTAGRAM, Duration.ofDays(3)));
        publish(pub("Reel", null, null, null, Platform.INSTAGRAM, Duration.ofDays(3)));
        assertThat(meta.containers.get(0)).containsEntry("caption", "Texto");
        assertThat(meta.containers.get(1)).containsEntry("caption", "#a");
        assertThat(meta.containers.get(2)).doesNotContainKey("caption");
        assertThat(meta.containers.get(3)).doesNotContainKey("caption");
    }

    @Test
    void aVideoPieceGoesAsAReel() throws IOException {
        attach("a.mp4");
        publish(pub("Video"));
        assertThat(meta.containers).containsExactly(params("caption", "Texto\n\n#a", "media_type", "REELS", "upload_type", "resumable"));
    }

    @Test
    void aSingleImagePostGoesWithItsPublicLink() throws IOException {
        Path image = attach("a.jpg");
        link(image, "https://drive/a.jpg");
        Outcome outcome = publish(pub("Foto"));
        assertThat(outcome).isEqualTo(new Outcome.Published("media-1", "https://instagram.com/p/1", null));
        assertThat(meta.containers).containsExactly(params("caption", "Texto\n\n#a", "image_url", "https://drive/a.jpg"));
        assertThat(meta.uploads).isEmpty();
        assertThat(meta.published).containsExactly("c-1");
    }

    @Test
    void aSingleVideoPostGoesAsAReelWithoutBeingAStory() throws IOException {
        attach("a.mov");
        publish(pub("Foto"));
        assertThat(meta.containers).containsExactly(params("caption", "Texto\n\n#a", "media_type", "REELS", "upload_type", "resumable"));
        assertThat(meta.published).containsExactly("c-1");
    }

    @Test
    void aStoryOfAnImageGoesAsStoriesWithItsLinkAndAStoryOfAVideoIsUploaded() throws IOException {
        Path image = attach("a.png");
        link(image, "https://drive/a.png");
        publish(pub("Historia"));
        assertThat(meta.containers).containsExactly(params("media_type", "STORIES", "image_url", "https://drive/a.png"));
        assertThat(meta.published).containsExactly("c-1");

        files.byPublication.clear();
        meta.containers.clear();
        Path video = attach("b.mp4");
        publish(pub("Historia"));
        assertThat(meta.containers).containsExactly(params("media_type", "STORIES", "upload_type", "resumable"));
        assertThat(meta.uploads).containsExactly("c-1|" + video.getFileName());
        assertThat(meta.published).containsExactly("c-1", "c-1");
    }

    @Test
    void aCarouselCreatesEachChildThenTheCarouselWithTheirIdentifiers() throws IOException {
        Path image = attach("a.jpg");
        Path video = attach("b.mp4");
        link(image, "https://drive/a.jpg");

        Outcome outcome = publish(pub("Carrusel"));

        assertThat(outcome).isInstanceOf(Outcome.Published.class);
        assertThat(meta.containers).containsExactly(
                params("is_carousel_item", "true", "image_url", "https://drive/a.jpg"),
                params("is_carousel_item", "true", "media_type", "VIDEO", "upload_type", "resumable"),
                params("media_type", "CAROUSEL", "children", "c-1,c-2", "caption", "Texto\n\n#a"));
        assertThat(meta.uploads).containsExactly("c-2|" + video.getFileName());
        assertThat(meta.published).containsExactly("c-3");
    }

    @Test
    void aCarouselWithoutTextHasNoCaption() throws IOException {
        attach("a.mp4");
        attach("b.mp4");
        publish(pub("Carrusel", null, null, null, Platform.INSTAGRAM, Duration.ofDays(3)));
        assertThat(meta.containers.getLast()).doesNotContainKey("caption");
    }

    @Test
    void anImageWithoutItsLinkAtThePublishingHourFailsBeforeCreatingAnything() throws IOException {
        attach("a.jpg");
        assertThat(publish(pub("Foto"))).isEqualTo(failed("falta el enlace público de a.jpg"));
        assertThat(meta.containers).isEmpty();
    }

    // ------------------------------------------------------------------ Esperar a Meta

    @Test
    void itWaitsWhileMetaIsStillProcessingAndAcceptsAnAlreadyPublishedContainer() throws IOException {
        attach("a.mp4");
        AtomicInteger asked = new AtomicInteger();
        meta.states = id -> asked.incrementAndGet() < 3 ? state(InstagramContainerState.IN_PROGRESS) : state(InstagramContainerState.PUBLISHED);
        assertThat(publish(pub("Reel"))).isInstanceOf(Outcome.Published.class);
        assertThat(asked.get()).isEqualTo(3);
    }

    @Test
    void itGivesUpAfterTheMaximumNumberOfPollsWithoutRepeatingAnything() throws IOException {
        attach("a.mp4");
        AtomicInteger asked = new AtomicInteger();
        meta.states = id -> {
            asked.incrementAndGet();
            return state(InstagramContainerState.IN_PROGRESS);
        };
        assertThat(publish(pub("Reel"))).isEqualTo(failed("Meta tardó demasiado en procesar el contenido"));
        assertThat(asked.get()).isEqualTo(3);
        assertThat(meta.containers).hasSize(1);
        assertThat(meta.published).isEmpty();
    }

    @Test
    void anErrorOrExpiredContainerIsNotPublishedAndSaysWhy() throws IOException {
        attach("a.mp4");
        meta.states = id -> new InstagramContainer(InstagramContainerState.ERROR, "vídeo corrupto");
        assertThat(publish(pub("Reel"))).isEqualTo(failed("Meta no pudo procesar el contenido (ERROR: vídeo corrupto)"));
        meta.states = id -> state(InstagramContainerState.EXPIRED);
        assertThat(publish(pub("Reel"))).isEqualTo(failed("Meta no pudo procesar el contenido (EXPIRED)"));
        assertThat(meta.published).isEmpty();
    }

    @Test
    void ifTheWaitIsInterruptedItStopsAndKeepsTheInterruption() throws IOException {
        attach("a.mp4");
        route = route(1);
        meta.states = id -> state(InstagramContainerState.IN_PROGRESS);
        Thread.currentThread().interrupt();
        assertThat(publish(pub("Reel"))).isEqualTo(failed("interrumpida mientras esperaba a Meta"));
        assertThat(Thread.interrupted()).isTrue();
    }

    @Test
    void aMetaErrorCreatingTheContainerIsAFailureNotADoubt() throws IOException {
        attach("a.mp4");
        meta.createFailure = n -> rejected("Formato rechazado");
        assertThat(publish(pub("Reel"))).isEqualTo(failed("Formato rechazado"));
    }

    // ------------------------------------------------------------------ Si falla media_publish

    private void publishFails() { meta.failPublish = rejected("Error 500"); }

    @Test
    void ifPublishingFailsButTheContainerIsStillFinishedItIsASureFailure() throws IOException {
        attach("a.mp4");
        publishFails();
        assertThat(publish(pub("Reel"))).isEqualTo(failed("Error 500"));
    }

    @Test
    void ifPublishingFailsAndTheContainerSaysPublishedItIsADoubt() throws IOException {
        attach("a.mp4");
        publishFails();
        AtomicInteger asked = new AtomicInteger();
        meta.states = id -> asked.incrementAndGet() == 1 ? state(InstagramContainerState.FINISHED) : state(InstagramContainerState.PUBLISHED);
        assertThat(publish(pub("Reel"))).isEqualTo(new Outcome.Doubt("Meta consta que la publicó aunque dio un error (Error 500)"));
    }

    @Test
    void ifPublishingFailsAndTheContainerIsInAnyOtherStateItIsADoubtNamingIt() throws IOException {
        attach("a.mp4");
        publishFails();
        AtomicInteger asked = new AtomicInteger();
        meta.states = id -> asked.incrementAndGet() == 1 ? state(InstagramContainerState.FINISHED) : state(InstagramContainerState.IN_PROGRESS);
        assertThat(publish(pub("Reel")))
                .isEqualTo(new Outcome.Doubt("Meta dio un error al publicar (Error 500) y el contenedor quedó en IN_PROGRESS"));
    }

    @Test
    void ifTheContainerCannotBeCheckedAfterThePublishErrorItIsADoubtWithBothMessages() throws IOException {
        attach("a.mp4");
        publishFails();
        AtomicInteger asked = new AtomicInteger();
        meta.states = id -> {
            if (asked.incrementAndGet() == 1) return state(InstagramContainerState.FINISHED);
            throw new InstagramException(InstagramException.Kind.UNCERTAIN, "sin red");
        };
        assertThat(publish(pub("Reel"))).isEqualTo(new Outcome.Doubt(
                "Meta dio un error al publicar (Error 500) y no se pudo comprobar si la publicó: sin red"));
    }

    @Test
    void publishedWithoutALinkYetStillCountsAsPublished() throws IOException {
        attach("a.mp4");
        meta.failPermalink = new InstagramException(InstagramException.Kind.REJECTED, "aún no");
        assertThat(publish(pub("Reel"))).isEqualTo(new Outcome.Published("media-1", null, null));
        meta.failPermalink = null;
        meta.permalink = null;
        assertThat(publish(pub("Reel"))).isEqualTo(new Outcome.Published("media-1", null, null));
    }

    // ------------------------------------------------------------------ Sonido del reel

    private PublicationSound network(String track) { return PublicationSound.of("network", track); }

    private Publication reelWithSound(String track) {
        return pub("Reel", "Texto", "#a", network(track), Platform.INSTAGRAM, Duration.ofDays(3));
    }

    @Test
    void aClearMatchForTheTrackIsAttachedAndTheWarningIsTheSoftOne() throws IOException {
        attach("a.mp4");
        meta.music = List.of(new InstagramAudio("aud-1", "Mi Tema!", "Litoques"), new InstagramAudio("aud-2", "Otro", "Litoques"));

        Outcome outcome = publish(reelWithSound("mi tema"));

        assertThat(outcome).isEqualTo(new Outcome.Published("media-1", "https://instagram.com/p/1", PublishingEngine.SOUND_ATTACHED_FLAG));
        assertThat(meta.containers).containsExactly(params("caption", "Texto\n\n#a", "audio_configuration", "{\"audio_id\":\"aud-1\"}",
                "media_type", "REELS", "upload_type", "resumable"));
        assertThat(meta.musicQueries).containsExactly("mi tema");
        assertThat(meta.published).containsExactly("c-1");
    }

    @Test
    void theArtistMustBeLitoquesWhateverTheCaseAndTheTitleMustMatchIgnoringPunctuationAndAccents() throws IOException {
        attach("a.mp4");
        meta.music = List.of(new InstagramAudio("aud-1", "Canción: ¡Uno!", "DISCO DE LITOQUES (oficial)"));
        assertThat(((Outcome.Published) publish(reelWithSound("cancion uno"))).warning()).isEqualTo(PublishingEngine.SOUND_ATTACHED_FLAG);
        assertThat(meta.containers.getFirst()).containsKey("audio_configuration");
    }

    @Test
    void withoutAClearMatchTheReelGoesWithoutSoundAndTheWarningAsksRaulToChooseIt() throws IOException {
        attach("a.mp4");
        String missing = "Falta elegir el sonido «Tema» en Instagram";
        // Sin resultados
        assertThat(((Outcome.Published) publish(reelWithSound("Tema"))).warning()).isEqualTo(missing);
        // Título distinto, artista distinto, sin artista
        meta.music = List.of(new InstagramAudio("a", "Otro", "Litoques"), new InstagramAudio("b", "Tema", "Otro artista"),
                new InstagramAudio("c", "Tema", null));
        assertThat(((Outcome.Published) publish(reelWithSound("Tema"))).warning()).isEqualTo(missing);
        // Un solo título que vale, pero de otro artista
        meta.music = List.of(new InstagramAudio("b", "Tema", "Otro artista"));
        assertThat(((Outcome.Published) publish(reelWithSound("Tema"))).warning()).isEqualTo(missing);
        // Dos sonidos distintos que valen
        meta.music = List.of(new InstagramAudio("a", "Tema", "Litoques"), new InstagramAudio("b", "Tema", "Litoques"));
        assertThat(((Outcome.Published) publish(reelWithSound("Tema"))).warning()).isEqualTo(missing);
        assertThat(meta.containers).allSatisfy(c -> assertThat(c).doesNotContainKey("audio_configuration"));
    }

    @Test
    void theSameSoundListedTwiceIsOneMatchAndOddCharactersAreRemovedFromItsId() throws IOException {
        attach("a.mp4");
        meta.music = List.of(new InstagramAudio("a\"b\\c", "Tema", "Litoques"), new InstagramAudio("a\"b\\c", "Tema", "Litoques"));
        publish(reelWithSound("Tema"));
        assertThat(meta.containers.getFirst()).containsEntry("audio_configuration", "{\"audio_id\":\"abc\"}");
    }

    @Test
    void ifTheMusicSearchFailsTheReelIsPublishedWithoutSound() throws IOException {
        attach("a.mp4");
        meta.failMusic = new InstagramException(InstagramException.Kind.REJECTED, "sin permiso");
        Outcome.Published published = (Outcome.Published) publish(reelWithSound("Tema"));
        assertThat(published.warning()).isEqualTo("Falta elegir el sonido «Tema» en Instagram");
        assertThat(meta.containers).hasSize(1);
    }

    @Test
    void theWarningOnlyExistsWhenTheSoundIsChosenInTheNetworkAndAnonymousTracksAreNamedWithoutQuotes() throws IOException {
        attach("a.mp4");
        assertThat(((Outcome.Published) publish(pub("Reel"))).warning()).isNull();
        assertThat(((Outcome.Published) publish(pub("Reel", "T", null, PublicationSound.of("litoques_track", "Tema"), Platform.INSTAGRAM,
                Duration.ofDays(3)))).warning()).isNull();
        assertThat(meta.musicQueries).isEmpty();
        assertThat(((Outcome.Published) publish(pub("Reel", "T", null, PublicationSound.of("network", null), Platform.INSTAGRAM,
                Duration.ofDays(3)))).warning()).isEqualTo("Falta elegir el sonido en Instagram");
    }

    @Test
    void ifMetaDoesNotProcessTheReelWithSoundItIsRepeatedWithoutIt() throws IOException {
        attach("a.mp4");
        meta.music = List.of(new InstagramAudio("aud-1", "Tema", "Litoques"));
        meta.states = id -> id.equals("c-1") ? new InstagramContainer(InstagramContainerState.ERROR, "audio no válido")
                : state(InstagramContainerState.FINISHED);

        Outcome.Published published = (Outcome.Published) publish(reelWithSound("Tema"));

        assertThat(published.warning()).isEqualTo("Falta elegir el sonido «Tema» en Instagram");
        assertThat(meta.containers).hasSize(2);
        assertThat(meta.containers.get(0)).containsKey("audio_configuration");
        assertThat(meta.containers.get(1)).doesNotContainKey("audio_configuration");
        assertThat(meta.published).containsExactly("c-2");
    }

    @Test
    void ifMetaRejectsTheContainerWithSoundItIsRepeatedWithoutItButOtherErrorsAreNot() throws IOException {
        attach("a.mp4");
        meta.music = List.of(new InstagramAudio("aud-1", "Tema", "Litoques"));
        meta.createFailure = n -> n == 1 ? rejected("audio rechazado") : null;
        assertThat(publish(reelWithSound("Tema"))).isInstanceOf(Outcome.Published.class);
        assertThat(meta.containers).hasSize(1);
        assertThat(meta.containers.getFirst()).doesNotContainKey("audio_configuration");

        for (InstagramException.Kind kind : List.of(InstagramException.Kind.UNCERTAIN, InstagramException.Kind.INVALID_KEY)) {
            meta.containers.clear();
            meta.published.clear();
            meta.createCalls = 0;
            // Solo falla el primer intento: si se repitiera sin sonido, el segundo saldría bien y se publicaría
            meta.createFailure = n -> n == 1 ? new InstagramException(kind, "fallo " + kind) : null;
            assertThat(publish(reelWithSound("Tema"))).as(kind.toString()).isEqualTo(failed("fallo " + kind));
            assertThat(meta.createCalls).as(kind.toString()).isEqualTo(1);
            assertThat(meta.containers).isEmpty();
            assertThat(meta.published).isEmpty();
        }
    }

    @Test
    void ifWaitingForTheReelWithSoundRunsOutNothingIsRepeatedBecauseMetaMayStillBeAtIt() throws IOException {
        attach("a.mp4");
        meta.music = List.of(new InstagramAudio("aud-1", "Tema", "Litoques"));
        meta.states = id -> state(InstagramContainerState.IN_PROGRESS);
        assertThat(publish(reelWithSound("Tema"))).isEqualTo(failed("Meta tardó demasiado en procesar el contenido"));
        assertThat(meta.containers).hasSize(1);
    }

    // ------------------------------------------------------------------ Comprobar después

    @Test
    void checkingAsksMetaForTheLinkOfThePublishedMedia() {
        assertThat(route.check(pub("Reel"), jobWith("media-1"), NOW)).contains(new Outcome.Published("media-1", "https://instagram.com/p/1"));
        meta.permalink = null;
        assertThat(route.check(pub("Reel"), jobWith("media-1"), NOW)).contains(new Outcome.NotYet("Meta aún no da el enlace"));
        meta.failPermalink = rejected("Meta caído");
        assertThat(route.check(pub("Reel"), jobWith("media-1"), NOW)).contains(new Outcome.NotYet("Meta caído"));
    }

    @Test
    void checkingWithoutAKeyWaitsAndWithoutAnIdentifierFails() {
        assertThat(route.check(pub("Reel"), jobWith(null), NOW)).contains(failed("sin identificador de Meta"));
        when(credentials.activeToken()).thenReturn(Optional.empty());
        assertThat(route.check(pub("Reel"), jobWith("media-1"), NOW)).contains(new Outcome.NotYet("la clave de la API de Instagram ya no está"));
    }
}
