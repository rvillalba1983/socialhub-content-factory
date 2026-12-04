package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiOrders;
import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.promotion.PromotionQueries.BrandRef;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.PublerAccountRepository;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationFileRepository;
import com.socialhub.publishing.domain.PublicationRepository;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.PublishJob;
import com.socialhub.publishing.domain.PublishJobRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cuenta de Publer por marca y red: sin ella no se crea el encargo (queda retenida), el tope de publicaciones
 * programadas del plan gratuito se cuenta por cuenta y red sumando marcas, y los encargos dicen en qué cuenta programar.
 */
class PublerRouteTest {

    static final String TIKTOK_ACCOUNT = "Lito · Litoques · El DeLito";
    static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
    /** Las publicaciones son de aquí a 20 días: hay tiempo de sobra para Publer (8 h). */
    static final LocalDate DAY = LocalDate.now(MADRID).plusDays(20);
    static final Instant NOW = Instant.now();

    private final AiOrders orders = mock(AiOrders.class);
    private final PublerAccountRepository accounts = mock(PublerAccountRepository.class);
    private final PublishJobRepository jobs = mock(PublishJobRepository.class);
    private final PublicationRepository publications = mock(PublicationRepository.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final PublishingQueriesService queries = mock(PublishingQueriesService.class);
    private final PublicationFileRepository files = mock(PublicationFileRepository.class);
    private final PublishingEngine engine = mock(PublishingEngine.class);
    private final com.socialhub.settings.PublishSettings settings = mock(com.socialhub.settings.PublishSettings.class);

    private final List<PublishJob> open = new ArrayList<>();

    @BeforeEach
    void twoBrandsSharingTheTikTokAccount() {
        when(promotions.brandRefs()).thenReturn(List.of(new BrandRef("el-delito", "El DeLito"), new BrandRef("litoques", "Litoques")));
        when(promotions.brandOf("promo-delito")).thenReturn("el-delito");
        when(promotions.brandOf("promo-litoques")).thenReturn("litoques");
        when(accounts.account("el-delito", Platform.TIKTOK)).thenReturn(Optional.of(TIKTOK_ACCOUNT));
        when(accounts.account("litoques", Platform.TIKTOK)).thenReturn(Optional.of(TIKTOK_ACCOUNT));
        when(accounts.brandsUsing(TIKTOK_ACCOUNT, Platform.TIKTOK)).thenReturn(List.of("el-delito", "litoques"));
        when(accounts.brandsUsing("Litoques", Platform.INSTAGRAM)).thenReturn(List.of("litoques"));
        when(jobs.withStatus(any())).thenAnswer(i -> open);
        when(settings.minMarginFor(anyString())).thenReturn(java.time.Duration.ofMinutes(30));
        when(orders.submitInternal(anyString(), eq(AiRequestType.PUBLER_SCHEDULE), anyString(), anyString(), anyList())).thenReturn("task-1");
    }

    private PublerRoute route() {
        var capacity = new PublerCapacity(jobs, publications, promotions, accounts, 10);
        return new PublerRoute(orders, accounts, capacity, promotions, settings, Clock.fixed(NOW, ZoneId.of("UTC")));
    }

    private Publication publication(String id, String promotion, Platform platform, int dayOffset) {
        var p = Publication.builder().id(id).promotionId(promotion).platform(platform).type("Reel").title("Título " + id)
                .scheduledOn(DAY.plusDays(dayOffset)).scheduledTime(LocalTime.of(19, 0)).status(PublicationStatus.SCHEDULED)
                .caption("Texto").hashtags("#poesia").build();
        when(publications.findById(id)).thenReturn(Optional.of(p));
        return p;
    }

    /** Una publicación ya programada en Publer (o con el encargo en curso). */
    private void inPubler(Publication p, PublishJob.Status status, String task) {
        open.add(new PublishJob(p.getId(), status, 0, "Publer", task, List.of(), null, null, null, 1, null, null, null, null, List.of(), NOW, NOW, 0));
    }

    private PublishJob job(Publication p) {
        return PublishJob.start(p.getId(), NOW, 0);
    }

    @Test
    void withoutThePublerAccountOfTheBrandNoOrderIsCreatedAndItStaysHeldWithTheReason() {
        when(accounts.account("litoques", Platform.TIKTOK)).thenReturn(Optional.empty());
        var p = publication("p1", "promo-litoques", Platform.TIKTOK, 0);

        var outcome = route().schedule(p, job(p), NOW);

        assertThat(outcome).isEqualTo(new PublishRoute.Outcome.Held("Falta la cuenta de Publer de Litoques para TikTok"));
        verify(orders, never()).submitInternal(any(), any(), any(), any(), any());
    }

    @Test
    void theAccountOfOneNetworkDoesNotCoverTheOther() {
        when(accounts.account("litoques", Platform.INSTAGRAM)).thenReturn(Optional.empty());
        var p = publication("p1", "promo-litoques", Platform.INSTAGRAM, 0);
        assertThat(route().schedule(p, job(p), NOW))
                .isEqualTo(new PublishRoute.Outcome.Held("Falta la cuenta de Publer de Litoques para Instagram"));
    }

    @Test
    void ifNoPcPassFitsBeforePublersLimitNoOrderIsCreated() {
        var p = publication("p1", "promo-litoques", Platform.TIKTOK, 0);
        // Publicación a las 19:00: el límite de Publer es a las 11:00 y la última pasada del PC antes es la de las 10:50
        Instant at = p.scheduledAt();
        // Desde 10 h antes (9:00) todavía llega la de las 10:50; entre las 10:45 y el límite, no
        Instant fits = at.minus(java.time.Duration.ofHours(10));
        Instant late = at.minus(java.time.Duration.ofHours(8)).minus(java.time.Duration.ofMinutes(5));
        assertThat(route().schedule(p, job(p), fits)).isInstanceOf(PublishRoute.Outcome.Pending.class);
        var outcome = route().schedule(p, job(p), late);
        assertThat(outcome).isInstanceOf(PublishRoute.Outcome.Failed.class);
        assertThat(((PublishRoute.Outcome.Failed) outcome).reason()).contains("ninguna pasada de Claude con Chrome");
    }

    @Test
    void aNewScheduleWaitsWhileClaudeIsStillDeletingTheOldEntry() {
        var p = publication("p-hold", "promo-litoques", Platform.TIKTOK, 3);
        when(orders.inProgress("promo-litoques", AiRequestType.PUBLER_CANCEL, "p-hold")).thenReturn(true);

        assertThat(route().schedule(p, job(p), NOW)).isInstanceOf(PublishRoute.Outcome.Held.class);
        verify(orders, never()).submitInternal(anyString(), eq(AiRequestType.PUBLER_SCHEDULE), anyString(), anyString(), anyList());

        // Cuando el borrado termina (o no hay ninguno), la programación sigue como siempre
        when(orders.inProgress("promo-litoques", AiRequestType.PUBLER_CANCEL, "p-hold")).thenReturn(false);
        assertThat(route().schedule(p, job(p), NOW)).isEqualTo(new PublishRoute.Outcome.Pending("task-1"));
    }

    @Test
    void withTheAccountTheOrderIsCreated() {
        var p = publication("p1", "promo-litoques", Platform.TIKTOK, 0);
        assertThat(route().schedule(p, job(p), NOW)).isEqualTo(new PublishRoute.Outcome.Pending("task-1"));
        verify(orders).submitInternal(eq("promo-litoques"), eq(AiRequestType.PUBLER_SCHEDULE), anyString(), anyString(), eq(List.of("p1")));
    }

    @Test
    void theTikTokLimitIsCountedAcrossTheTwoBrandsThatShareTheAccount() {
        // 5 de El DeLito y 4 de Litoques: 9 en la cuenta compartida, todavía cabe una
        IntStream.range(0, 5).forEach(n -> inPubler(publication("d" + n, "promo-delito", Platform.TIKTOK, n), PublishJob.Status.SCHEDULED, null));
        IntStream.range(0, 4).forEach(n -> inPubler(publication("l" + n, "promo-litoques", Platform.TIKTOK, n), PublishJob.Status.SCHEDULED, null));
        var tenth = publication("l9", "promo-litoques", Platform.TIKTOK, 9);
        assertThat(route().schedule(tenth, job(tenth), NOW)).isEqualTo(new PublishRoute.Outcome.Pending("task-1"));

        // Con la décima ya programada (de El DeLito), la undécima, de cualquiera de las dos marcas, queda en espera
        inPubler(publication("d9", "promo-delito", Platform.TIKTOK, 9), PublishJob.Status.SCHEDULED, null);
        var eleventhLitoques = publication("l10", "promo-litoques", Platform.TIKTOK, 10);
        var held = route().schedule(eleventhLitoques, job(eleventhLitoques), NOW);
        assertThat(held).isInstanceOfSatisfying(PublishRoute.Outcome.Held.class, h -> assertThat(h.reason())
                .contains("«" + TIKTOK_ACCOUNT + "»").contains("10 publicaciones programadas").contains("en espera"));
        var eleventhDelito = publication("d10", "promo-delito", Platform.TIKTOK, 10);
        assertThat(route().schedule(eleventhDelito, job(eleventhDelito), NOW)).isInstanceOf(PublishRoute.Outcome.Held.class);
    }

    @Test
    void onlyThoseStillWaitingToBePublishedInThatAccountAndNetworkCount() {
        // Ocho que cuentan…
        IntStream.range(0, 8).forEach(n -> inPubler(publication("d" + n, "promo-delito", Platform.TIKTOK, n), PublishJob.Status.SCHEDULED, null));
        // …y otras que no: ya salieron (su hora pasó), son de otra red, de otra vía, están sin encargo en curso o son la propia
        var past = Publication.builder().id("past").promotionId("promo-delito").platform(Platform.TIKTOK).type("Reel").title("Antigua")
                .scheduledOn(LocalDate.now(MADRID).minusDays(1)).scheduledTime(LocalTime.of(10, 0)).status(PublicationStatus.PUBLISHING).build();
        when(publications.findById("past")).thenReturn(Optional.of(past));
        inPubler(past, PublishJob.Status.SCHEDULED, null);
        inPubler(publication("ig", "promo-litoques", Platform.INSTAGRAM, 1), PublishJob.Status.SCHEDULED, null);
        var other = publication("publora", "promo-delito", Platform.TIKTOK, 11);
        open.add(new PublishJob(other.getId(), PublishJob.Status.SCHEDULED, 1, "Publora", null, List.of(), null, null, null, 1, null, null,
                null, null, List.of(), NOW, NOW, 0));
        inPubler(publication("sin-encargo", "promo-delito", Platform.TIKTOK, 12), PublishJob.Status.WORKING, null);
        var mine = publication("mine", "promo-litoques", Platform.TIKTOK, 13);
        inPubler(mine, PublishJob.Status.SCHEDULED, null);

        // 8 + la propia (que no se cuenta) = 8: cabe. Con un encargo en curso más (9) y otro (10) ya no
        assertThat(route().schedule(mine, job(mine), NOW)).isEqualTo(new PublishRoute.Outcome.Pending("task-1"));
        inPubler(publication("en-curso-1", "promo-delito", Platform.TIKTOK, 14), PublishJob.Status.WORKING, "t-a");
        assertThat(route().schedule(mine, job(mine), NOW)).isEqualTo(new PublishRoute.Outcome.Pending("task-1"));
        inPubler(publication("en-curso-2", "promo-litoques", Platform.TIKTOK, 15), PublishJob.Status.WORKING, "t-b");
        assertThat(route().schedule(mine, job(mine), NOW)).isInstanceOf(PublishRoute.Outcome.Held.class);
    }

    @Test
    void aCancelledOneThatIsStillInPublerKeepsItsSlotUntilRaulDeletesIt() {
        IntStream.range(0, 9).forEach(n -> inPubler(publication("d" + n, "promo-delito", Platform.TIKTOK, n), PublishJob.Status.SCHEDULED, null));
        var next = publication("next", "promo-litoques", Platform.TIKTOK, 20);
        assertThat(route().schedule(next, job(next), NOW)).isEqualTo(new PublishRoute.Outcome.Pending("task-1"));

        // Raúl la sacó de «Programada» y sigue en Publer (aviso «Estaba programada en Publer»): ocupa el décimo hueco
        var stays = Publication.builder().id("stays").promotionId("promo-delito").platform(Platform.TIKTOK).type("Reel").title("Sigue")
                .scheduledOn(DAY.plusDays(30)).scheduledTime(LocalTime.of(19, 0)).status(PublicationStatus.APPROVED)
                .flag("Estaba programada en Publer: bórrala allí a mano").build();
        when(publications.findById("stays")).thenReturn(Optional.of(stays));
        open.add(new PublishJob("stays", PublishJob.Status.CANCELLED, 0, "Publer", null, List.of(), null, null, null, 1, null, null,
                null, null, List.of(), NOW, NOW, 0));
        assertThat(route().schedule(next, job(next), NOW)).isInstanceOf(PublishRoute.Outcome.Held.class);

        // Una cancelada sin ese aviso (Raúl ya la borró en Publer, o nunca llegó) no cuenta, ni una de otra vía ni una ya pasada
        var gone = Publication.builder().id("gone").promotionId("promo-delito").platform(Platform.TIKTOK).type("Reel").title("Borrada")
                .scheduledOn(DAY.plusDays(31)).scheduledTime(LocalTime.of(19, 0)).status(PublicationStatus.APPROVED).build();
        when(publications.findById("gone")).thenReturn(Optional.of(gone));
        open.removeIf(j -> j.getPublicationId().equals("stays"));
        open.add(new PublishJob("gone", PublishJob.Status.CANCELLED, 0, "Publer", null, List.of(), null, null, null, 1, null, null,
                null, null, List.of(), NOW, NOW, 0));
        assertThat(route().schedule(next, job(next), NOW)).isEqualTo(new PublishRoute.Outcome.Pending("task-1"));
    }

    @Test
    void theLimitIsTenByDefaultAndConfigurable() throws Exception {
        var parameter = PublerCapacity.class.getDeclaredConstructors()[0].getParameters()[4];
        assertThat(parameter.getAnnotation(Value.class).value()).isEqualTo("${socialhub.publer.scheduled-limit:10}");
    }

    // ------------------------------------------------------------------ Lo que lleva el encargo

    private PublerScheduleHandler handler() {
        return new PublerScheduleHandler(queries, files, engine, accounts, settings, Clock.fixed(NOW, ZoneId.of("UTC")));
    }

    private AiJob aiJob(Publication p, String brand) {
        return new AiJob("t-1", AiRequestType.PUBLER_SCHEDULE, p.getPromotionId(), brand, "Programar", "x", List.of(p.getId()), NOW);
    }

    @Test
    void theOrderSaysWhichPublerAccountAndTheTikTokOptions() {
        var p = publication("p1", "promo-litoques", Platform.TIKTOK, 0);
        when(queries.find("p1")).thenReturn(Optional.of(p));
        when(files.files("p1")).thenReturn(List.of());

        var inputs = handler().inputs(aiJob(p, "litoques"));

        assertThat(inputs.get("publer_account")).isEqualTo(TIKTOK_ACCOUNT);
        @SuppressWarnings("unchecked") var how = (List<String>) inputs.get("how");
        String text = String.join("\n", how);
        assertThat(text).contains("en la cuenta «" + TIKTOK_ACCOUNT + "» de Publer")
                .contains("«Todo el mundo»").contains("Comentarios, Dúo y Stitch").contains("los sonidos ya van en el vídeo");
    }

    @Test
    void theTwoBrandsOfTheSharedTikTokAccountGetTheSameAccountInTheirOrders() {
        var a = publication("a", "promo-delito", Platform.TIKTOK, 0);
        var b = publication("b", "promo-litoques", Platform.TIKTOK, 1);
        when(queries.find("a")).thenReturn(Optional.of(a));
        when(queries.find("b")).thenReturn(Optional.of(b));
        when(files.files(anyString())).thenReturn(List.of());
        assertThat(handler().inputs(aiJob(a, "el-delito")).get("publer_account")).isEqualTo(TIKTOK_ACCOUNT);
        assertThat(handler().inputs(aiJob(b, "litoques")).get("publer_account")).isEqualTo(TIKTOK_ACCOUNT);
    }

    @Test
    void instagramOrdersNameTheAccountButDoNotCarryTheTikTokOptions() {
        when(accounts.account("litoques", Platform.INSTAGRAM)).thenReturn(Optional.of("Litoques"));
        var p = publication("p1", "promo-litoques", Platform.INSTAGRAM, 0);
        when(queries.find("p1")).thenReturn(Optional.of(p));
        when(files.files("p1")).thenReturn(List.of());

        var inputs = handler().inputs(aiJob(p, "litoques"));

        assertThat(inputs.get("publer_account")).isEqualTo("Litoques");
        @SuppressWarnings("unchecked") var how = (List<String>) inputs.get("how");
        assertThat(String.join("\n", how)).contains("en la cuenta «Litoques» de Publer").doesNotContain("Todo el mundo").doesNotContain("Stitch");
    }

    @Test
    void ifTheAccountDisappearsBeforeTheOrderGoesOutClaudeIsToldNotToScheduleAnything() {
        when(accounts.account("litoques", Platform.TIKTOK)).thenReturn(Optional.empty());
        var p = publication("p1", "promo-litoques", Platform.TIKTOK, 0);
        when(queries.find("p1")).thenReturn(Optional.of(p));
        when(files.files("p1")).thenReturn(List.of());

        var inputs = handler().inputs(aiJob(p, "litoques"));

        assertThat(inputs).containsKey("publer_account");
        assertThat(inputs.get("publer_account")).isNull();
        @SuppressWarnings("unchecked") var how = (List<String>) inputs.get("how");
        assertThat(how).hasSize(1);
        assertThat(how.getFirst()).contains("no programes nada").contains("failed");
    }

    @Test
    void theCheckOrderNamesTheAccountToo() {
        var p = publication("p1", "promo-litoques", Platform.TIKTOK, 0);
        when(queries.find("p1")).thenReturn(Optional.of(p));
        when(files.files("p1")).thenReturn(List.of());
        when(engine.job("p1")).thenReturn(Optional.empty());
        var check = new PublishCheckHandler(queries, files, engine, accounts);

        var inputs = check.inputs(new AiJob("t-2", AiRequestType.PUBLISH_CHECK, "promo-litoques", "litoques", "Comprobar", "x", List.of("p1"), NOW));

        assertThat(inputs.get("publer_account")).isEqualTo(TIKTOK_ACCOUNT);
        @SuppressWarnings("unchecked") var how = (List<String>) inputs.get("how");
        assertThat(how.getFirst()).contains("en la cuenta «" + TIKTOK_ACCOUNT + "» de Publer");
    }

    @Test
    void theCalendarReadOrderListsThePublerAccountsOfTheBrand() {
        when(promotions.handleOf("litoques")).thenReturn("@litoques");
        when(promotions.promotionIdsOf("litoques")).thenReturn(List.of());
        when(promotions.brandOf("promo-litoques")).thenReturn("litoques");
        when(accounts.accounts("litoques")).thenReturn(Map.of(Platform.INSTAGRAM, "Litoques", Platform.TIKTOK, TIKTOK_ACCOUNT));
        var read = new CalendarReadHandler(queries, promotions, mock(ExternalCalendarService.class), accounts);

        var inputs = read.inputs(new AiJob("t-3", AiRequestType.CALENDAR_READ, "promo-litoques", "litoques", "Leer", "x",
                List.of(DAY.toString()), NOW));

        assertThat(inputs.get("publer_accounts")).isEqualTo(Map.of("INSTAGRAM", "Litoques", "TIKTOK", TIKTOK_ACCOUNT));
        @SuppressWarnings("unchecked") var how = (List<String>) inputs.get("how");
        assertThat(how.getFirst()).contains("publer_accounts");
        assertThat(JsonMapper.builder().build().writeValueAsString(inputs)).contains("Lito · Litoques · El DeLito");
    }

    // ------------------------------------------------------------------ Bloque 4 de la fase 13

    private Publication withNoteAndSound(String id, Platform platform, com.socialhub.publishing.domain.PublicationSound sound) {
        var p = Publication.builder().id(id).promotionId("promo-delito").platform(platform).type("Reel").title("Prueba 2 de trabajo")
                .scheduledOn(DAY).scheduledTime(LocalTime.of(19, 0)).status(PublicationStatus.SCHEDULED)
                .caption("Texto público").hashtags("#poesia").note("Prueba de TikTok, sin música").sound(sound).build();
        when(publications.findById(id)).thenReturn(Optional.of(p));
        when(queries.find(id)).thenReturn(Optional.of(p));
        when(files.files(id)).thenReturn(List.of());
        return p;
    }

    @Test
    void thePublerOrderNeverCarriesTheWorkTitleNorTheInternalNoteNorTheSound() throws Exception {
        var sound = new com.socialhub.publishing.domain.PublicationSound(com.socialhub.publishing.domain.PublicationSound.Mode.NETWORK, "Púa");
        var p = withNoteAndSound("p1", Platform.TIKTOK, sound);

        var inputs = handler().inputs(aiJob(p, "el-delito"));

        String text = JsonMapper.builder().build().writeValueAsString(inputs.get("publication"));
        // Lo que se escribe en la red sale solo de su texto y sus hashtags
        assertThat(text).contains("Texto público").contains("#poesia");
        assertThat(text).doesNotContain("Prueba").doesNotContain("trabajo").doesNotContain("sin música").doesNotContain("Púa");
        assertThat(((Map<?, ?>) inputs.get("publication")).keySet().stream().map(Object::toString).toList())
                .doesNotContain("title", "note", "flag", "confirmation", "sound", "status");
    }

    @Test
    void networkSoundIsNotAddedFromPublerButRaulIsToldToChooseItThere() {
        var network = new com.socialhub.publishing.domain.PublicationSound(com.socialhub.publishing.domain.PublicationSound.Mode.NETWORK, "Púa");
        var p = withNoteAndSound("p1", Platform.TIKTOK, network);

        @SuppressWarnings("unchecked") var how = (List<String>) handler().inputs(aiJob(p, "el-delito")).get("how");

        String text = String.join("\n", how);
        assertThat(text).contains("NO añadas música ni sonidos desde Publer").contains("«Púa»").contains("no es texto público")
                .contains("outputs.note").doesNotContain("los sonidos ya van en el vídeo");
    }

    @Test
    void withNoSoundOrATrackInTheVideoNothingIsAddedFromPublerAndThereIsNoWarning() {
        for (var sound : List.of(com.socialhub.publishing.domain.PublicationSound.NONE,
                new com.socialhub.publishing.domain.PublicationSound(com.socialhub.publishing.domain.PublicationSound.Mode.LITOQUES_TRACK, "Púa"))) {
            var p = withNoteAndSound("p1", Platform.TIKTOK, sound);
            @SuppressWarnings("unchecked") var how = (List<String>) handler().inputs(aiJob(p, "el-delito")).get("how");
            String text = String.join("\n", how);
            assertThat(text).contains("no añadas música ni sonidos de la biblioteca de TikTok").doesNotContain("Raúl elegirá");
        }
    }

    @Test
    void theNetworkSoundWarningTravelsInTheResultOfTheTask() {
        var network = new com.socialhub.publishing.domain.PublicationSound(com.socialhub.publishing.domain.PublicationSound.Mode.NETWORK, "Púa");
        var p = withNoteAndSound("p1", Platform.TIKTOK, network);
        when(engine.scheduled(anyString(), anyString(), any(), any())).thenReturn("Programada en Publer");
        var outputs = JsonMapper.builder().build().readTree("{\"scheduled\":true,\"scheduled_for\":\"" + p.scheduledAt().atZone(ZoneId.of("UTC")).toOffsetDateTime() + "\"}");

        String result = handler().apply(aiJob(p, "el-delito"), outputs, outputs);

        assertThat(result).startsWith("Programada en Publer").contains("Falta elegir el sonido «Púa» en TikTok");
    }

    @Test
    void thePublerOrderTellsClaudeTheMinimumMarginAndItsDeadlineNeverPassesIt() {
        // Margen de 24 h (el máximo): el límite del encargo es el margen, no las 8 h de Publer
        when(settings.minMarginFor("TIKTOK")).thenReturn(java.time.Duration.ofHours(24));
        var p = withNoteAndSound("p1", Platform.TIKTOK, com.socialhub.publishing.domain.PublicationSound.NONE);
        var job = aiJob(p, "el-delito");

        assertThat(handler().deadline(job)).isEqualTo(p.scheduledAt().minus(java.time.Duration.ofHours(24)));
        var inputs = handler().inputs(job);
        assertThat(inputs.get("min_publish_margin_minutes")).isEqualTo(1440L);
        assertThat(String.join("\n", (List<String>) inputs.get("how"))).contains("al menos 1440 minutos").contains("nunca se publica al instante");

        // Con el margen normal manda el límite de Publer (8 h)
        when(settings.minMarginFor("TIKTOK")).thenReturn(java.time.Duration.ofMinutes(30));
        assertThat(handler().deadline(job)).isEqualTo(PublerRoute.deadline(p.scheduledAt()));
    }

    @Test
    void anOrderThatCanNoLongerBeScheduledIsNotSentToClaude() {
        var p = withNoteAndSound("p1", Platform.TIKTOK, com.socialhub.publishing.domain.PublicationSound.NONE);
        var job = aiJob(p, "el-delito");
        var live = new PublishJob("p1", PublishJob.Status.WORKING, 0, "Publer", "t-1", List.of(), null, null, null, 1, null, null, null, null,
                List.of(), NOW, NOW, 0);

        // Su encargo vigente es este: sale
        when(engine.job("p1")).thenReturn(Optional.of(live));
        assertThat(handler().obsolete(job)).isFalse();
        // Otro encargo lo sustituyó, o ya no hay programación en marcha: no sale
        when(engine.job("p1")).thenReturn(Optional.of(new PublishJob("p1", PublishJob.Status.WORKING, 0, "Publer", "t-2", List.of(), null, null,
                null, 1, null, null, null, null, List.of(), NOW, NOW, 0)));
        assertThat(handler().obsolete(job)).isTrue();
        when(engine.job("p1")).thenReturn(Optional.of(new PublishJob("p1", PublishJob.Status.CANCELLED, 0, "Publer", null, List.of(), null, null,
                null, 1, null, null, null, null, List.of(), NOW, NOW, 0)));
        assertThat(handler().obsolete(job)).isTrue();
        // Cancelada, o sin el margen mínimo por delante: tampoco
        when(engine.job("p1")).thenReturn(Optional.of(live));
        when(settings.minMarginFor("TIKTOK")).thenReturn(java.time.Duration.ofDays(30));
        assertThat(handler().obsolete(job)).isTrue();
    }

    @Test
    void askingForANewPublerOrderCancelsTheOpenOnesOfThePublicationFirst() {
        var p = publication("p1", "promo-litoques", Platform.TIKTOK, 0);
        var inOrder = org.mockito.Mockito.inOrder(orders);

        route().schedule(p, job(p), NOW);

        inOrder.verify(orders).supersede("promo-litoques", AiRequestType.PUBLER_SCHEDULE, "p1", null, AiOrders.REPLACED);
        inOrder.verify(orders).submitInternal(eq("promo-litoques"), eq(AiRequestType.PUBLER_SCHEDULE), anyString(), anyString(), eq(List.of("p1")));
    }

    @Test
    void takingThePublicationOutOfScheduledWithdrawsTheOrderThatWasStillPending() {
        var p = publication("p1", "promo-litoques", Platform.TIKTOK, 0);
        route().withdrawPending(p, job(p));
        verify(orders).supersede("promo-litoques", AiRequestType.PUBLER_SCHEDULE, "p1", null,
                "Retirada porque la publicación ya no está programada");
    }

    @Test
    void aCancelledPublicationPendingToBeDeletedInPublerKeepsItsSlotUntilClaudeDeletesIt() {
        var mine = publication("mine", "promo-delito", Platform.TIKTOK, 1);
        var pending = publication("pending", "promo-delito", Platform.TIKTOK, 2);
        var removed = publication("removed", "promo-delito", Platform.TIKTOK, 3);
        for (var p : List.of(pending, removed)) {
            open.add(new PublishJob(p.getId(), PublishJob.Status.CANCELLED, 0, "Publer", null, List.of(), null, null, null, 1, null, null, null,
                    null, List.of(), NOW, NOW, 0));
        }
        pending.flag("Pendiente de borrar en Publer");
        removed.flag("Cancelada en Publer");

        assertThat(new PublerCapacity(jobs, publications, promotions, accounts, 10).used(TIKTOK_ACCOUNT, Platform.TIKTOK, mine.getId(), NOW)).isEqualTo(1);
    }

    @Test
    void withAMarginOverEightHoursTheOrderUsesTheSameLimitAsTheHandlerAndFailsWhenItNoLongerFits() {
        var p = publication("p1", "promo-litoques", Platform.TIKTOK, 0);
        // La hora de publicación está a menos de 12 h de NOW y el margen de la red es de 12 h: ya no queda margen aunque falten más de 8 h
        when(settings.minMarginFor("TIKTOK")).thenReturn(java.time.Duration.between(NOW, p.scheduledAt()).plusHours(1));
        assertThat(PublerRoute.limit(p.scheduledAt(), settings.minMarginFor("TIKTOK"))).isBefore(NOW);

        var outcome = route().schedule(p, job(p), NOW);

        assertThat(outcome).isInstanceOf(PublishRoute.Outcome.Failed.class);
        assertThat(((PublishRoute.Outcome.Failed) outcome).reason()).contains("margen mínimo");
        verify(orders, never()).submitInternal(any(), any(), any(), any(), any());
        verify(orders, never()).supersede(any(), any(), any(), any(), any());
        // El encargo y la ruta comparten el límite
        when(queries.find("p1")).thenReturn(Optional.of(p));
        assertThat(handler().deadline(aiJob(p, "litoques"))).isEqualTo(PublerRoute.limit(p.scheduledAt(), settings.minMarginFor("TIKTOK")));
    }

    @Test
    void whenAnOrderIsCancelledUnsentTheEngineIsToldSoTheJobDoesNotKeepWaitingForIt() {
        var job = new AiJob("t1", AiRequestType.PUBLER_SCHEDULE, "promo-litoques", "litoques", "T", "G", List.of("p1"), NOW, null, false);
        handler().onCancelled(job, "Retirada: ya no hacía falta enviarla");
        verify(engine).taskCancelled("p1", "t1", "Retirada: ya no hacía falta enviarla");
    }

    @Test
    void aLateResultOfAWithdrawnOrderWarnsToDeleteItInPublerOnlyIfClaudeDidScheduleIt() {
        var job = new AiJob("t1", AiRequestType.PUBLER_SCHEDULE, "promo-litoques", "litoques", "T", "G", List.of("p1"), NOW, null, false);
        var json = tools.jackson.databind.json.JsonMapper.builder().build();
        when(engine.late("p1", "t1")).thenReturn("Revisa Publer y bórrala allí si sobra");

        assertThat(handler().late(job, json.readTree("{\"scheduled\":true}"), json.readTree("{}")))
                .isEqualTo("Revisa Publer y bórrala allí si sobra");
        assertThat(handler().late(job, json.readTree("{\"scheduled\":false}"), json.readTree("{}"))).isNull();
    }

    @Test
    void theNetworkSoundWarningNamesTheTrackAndTheNetwork() {
        var named = new com.socialhub.publishing.domain.PublicationSound(com.socialhub.publishing.domain.PublicationSound.Mode.NETWORK, "Púa");
        assertThat(PublerScheduleHandler.networkSound(named, "TikTok")).contains("Falta elegir el sonido «Púa» en TikTok");
    }

    // ------------------------------------------------------------------ La vía y el encargo: huecos de PIT

    /** Una publicación a esta distancia de NOW (en hora de Madrid, al minuto). */
    private Publication in(String id, java.time.Duration distance, PublicationStatus status) {
        return in(NOW, id, distance, status);
    }

    private Publication in(Instant base, String id, java.time.Duration distance, PublicationStatus status) {
        var local = base.plus(distance).atZone(MADRID).withSecond(0).withNano(0);
        var p = Publication.builder().id(id).promotionId("promo-litoques").platform(Platform.INSTAGRAM).type("Reel").title("Título " + id)
                .scheduledOn(local.toLocalDate()).scheduledTime(local.toLocalTime()).status(status).caption("Texto")
                .confirmation(status == PublicationStatus.PUBLISHED ? "Vista" : null).build();
        when(queries.find(id)).thenReturn(Optional.of(p));
        return p;
    }

    @Test
    void publerIsAlwaysConfiguredBecauseTheAccountIsCheckedPerPublication() {
        assertThat(route().configured()).isTrue();
    }

    @Test
    void withAMarginOfExactlyEightHoursTheFailureTalksAboutTheEightHoursNotAboutTheMargin() {
        var p = in("p1", java.time.Duration.ofHours(2), PublicationStatus.SCHEDULED);
        when(settings.minMarginFor("INSTAGRAM")).thenReturn(java.time.Duration.ofHours(8));

        var outcome = (PublishRoute.Outcome.Failed) route().schedule(p, job(p), NOW);
        assertThat(outcome.reason()).startsWith("quedan menos de 8 h");

        when(settings.minMarginFor("INSTAGRAM")).thenReturn(java.time.Duration.ofHours(9));
        var longer = (PublishRoute.Outcome.Failed) route().schedule(p, job(p), NOW);
        assertThat(longer.reason()).startsWith("queda menos del margen mínimo de publicación (540 minutos)");
    }

    @Test
    void theOrderOnlyGoesForAPublicationOfThePromotionAndWithASingleInput() {
        var p = in("p1", java.time.Duration.ofDays(2), PublicationStatus.SCHEDULED);
        var handler = handler();

        handler.validateOrder("promo-litoques", List.of("p1"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> handler.validateOrder("otra", List.of("p1")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("El encargo lleva una publicación de la promoción");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> handler.validateOrder("promo-litoques", List.of("nada")))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> handler.validateOrder("promo-litoques", List.of("p1", "p1")))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> handler.validateOrder("promo-litoques", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(p.getId()).isEqualTo("p1");
    }

    @Test
    void whatClaudeSeesOfAPublicationIsOnlyWhatIsWrittenOnTheNetworkWithItsFiles() {
        var p = in("p1", java.time.Duration.ofDays(2), PublicationStatus.SCHEDULED);
        when(files.files("p1")).thenReturn(List.of(
                new com.socialhub.publishing.domain.PublicationFile("G:/a.png", com.socialhub.publishing.domain.PublicationFile.Origin.values()[0], NOW, null, null),
                new com.socialhub.publishing.domain.PublicationFile("G:/b.png", com.socialhub.publishing.domain.PublicationFile.Origin.values()[0], NOW, null, null)));

        var view = PublerScheduleHandler.scheduleView(p, files);

        assertThat(view).containsOnly(Map.entry("id", "p1"), Map.entry("platform", "INSTAGRAM"), Map.entry("type", "Reel"), Map.entry("caption", "Texto"),
                Map.entry("scheduled_at", p.scheduledAt().toString()),
                Map.entry("timezone", "Europe/Madrid"), Map.entry("files", List.of("G:/a.png", "G:/b.png")));
    }

    @Test
    void theScheduleViewLeavesOutTheCaptionAndTheHashtagsThatAreNotThere() {
        var bare = Publication.builder().id("b1").promotionId("promo-litoques").platform(Platform.TIKTOK).type("Reel").title("T")
                .scheduledOn(DAY).scheduledTime(LocalTime.of(19, 0)).status(PublicationStatus.APPROVED).build();
        when(files.files("b1")).thenReturn(List.of());

        var view = PublerScheduleHandler.scheduleView(bare, files);

        assertThat(view).doesNotContainKeys("caption", "hashtags").containsEntry("files", List.of());
        // Con hashtags y sin texto, se ve solo lo que hay
        var tagged = Publication.builder().id("b2").promotionId("promo-litoques").platform(Platform.TIKTOK).type("Reel").title("T")
                .scheduledOn(DAY).scheduledTime(LocalTime.of(19, 0)).status(PublicationStatus.APPROVED).hashtags("#a").build();
        when(files.files("b2")).thenReturn(List.of());
        assertThat(PublerScheduleHandler.scheduleView(tagged, files)).containsEntry("hashtags", "#a").doesNotContainKey("caption");
    }

    @Test
    void thePublicationAsDataForAnOrderAddsTheTimeTheZoneAndTheFilesWithoutTheInternalNote() {
        var p = Publication.builder().id("n1").promotionId("promo-litoques").platform(Platform.INSTAGRAM).type("Reel").title("T")
                .scheduledOn(DAY).scheduledTime(LocalTime.of(19, 0)).status(PublicationStatus.APPROVED).note("para mí").build();
        when(files.files("n1")).thenReturn(List.of(
                new com.socialhub.publishing.domain.PublicationFile("G:/a.png", com.socialhub.publishing.domain.PublicationFile.Origin.values()[0], NOW, null, null)));

        var data = PublerScheduleHandler.publication(p, files);

        assertThat(data).doesNotContainKey("note").containsEntry("id", "n1").containsEntry("scheduled_at", p.scheduledAt().toString())
                .containsEntry("timezone", "Europe/Madrid").containsEntry("files", List.of("G:/a.png"));
    }

    @Test
    void theInputsNameTheAccountAndTheMarginOrTellClaudeNotToScheduleWithoutAnAccount() {
        var p = in("p1", java.time.Duration.ofDays(2), PublicationStatus.SCHEDULED);
        when(files.files("p1")).thenReturn(List.of());
        when(accounts.account("litoques", Platform.INSTAGRAM)).thenReturn(Optional.of("Litoques"));
        var job = aiJob(p, "litoques");

        var withAccount = handler().inputs(job);

        assertThat(withAccount).containsEntry("publer_account", "Litoques").containsEntry("min_publish_margin_minutes", 30L);
        assertThat((List<?>) withAccount.get("how")).hasSize(6).anyMatch(h -> h.toString().startsWith("Abre Publer"))
                .anyMatch(h -> h.toString().contains("en la cuenta «Litoques» de Publer"))
                .anyMatch(h -> h.toString().contains("al menos 30 minutos"));

        when(accounts.account("litoques", Platform.INSTAGRAM)).thenReturn(Optional.empty());
        var withoutAccount = handler().inputs(job);
        assertThat(withoutAccount).doesNotContainKey("min_publish_margin_minutes");
        assertThat(withoutAccount.get("publer_account")).isNull();
        assertThat((List<?>) withoutAccount.get("how")).hasSize(1)
                .first().asString().startsWith("La marca no tiene indicada su cuenta de Publer para INSTAGRAM");
    }

    @Test
    void anOrderIsObsoleteIfThePublicationIsGoneCancelledOrItsJobIsAnotherOrClosed() {
        var handler = handler();
        var p = in("p1", java.time.Duration.ofDays(2), PublicationStatus.SCHEDULED);
        var job = aiJob(p, "litoques");
        when(engine.job("p1")).thenReturn(Optional.empty());

        // Con margen, sin trabajo y con la publicación viva: sigue valiendo
        assertThat(handler.obsolete(job)).isFalse();
        // Ya no existe
        when(queries.find("p1")).thenReturn(Optional.empty());
        assertThat(handler.obsolete(job)).isTrue();
        // Cancelada
        in("p1", java.time.Duration.ofDays(2), PublicationStatus.CANCELLED);
        assertThat(handler.obsolete(job)).isTrue();
        in("p1", java.time.Duration.ofDays(2), PublicationStatus.SCHEDULED);
        // Su trabajo vigente tiene otro encargo o ya no está en marcha
        PublishJob.Status open = PublishJob.Status.WORKING;
        when(engine.job("p1")).thenReturn(Optional.of(publishJob("p1", open, "t-1")));
        assertThat(handler.obsolete(job)).isFalse();
        when(engine.job("p1")).thenReturn(Optional.of(publishJob("p1", open, "otro")));
        assertThat(handler.obsolete(job)).isTrue();
        when(engine.job("p1")).thenReturn(Optional.of(publishJob("p1", PublishJob.Status.FAILED, "t-1")));
        assertThat(handler.obsolete(job)).isTrue();
        when(engine.job("p1")).thenReturn(Optional.of(publishJob("p1", PublishJob.Status.PUBLISHED, "t-1")));
        assertThat(handler.obsolete(job)).isTrue();
    }

    private PublishJob publishJob(String publicationId, PublishJob.Status status, String taskId) {
        return new PublishJob(publicationId, status, 0, "Publer", taskId, List.of(), null, null, null, 1, null, null, null, null, List.of(), NOW, NOW, 0);
    }

    @Test
    void anOrderIsObsoleteFromTheMomentTheMarginIsNoLongerLeft() {
        // Un reloj redondo y lejos de un cambio de hora: a 30 minutos justos del margen no puede haber segundos de sobra
        Instant round = Instant.parse("2026-12-01T10:00:00Z");
        var handler = new PublerScheduleHandler(queries, files, engine, accounts, settings, Clock.fixed(round, ZoneId.of("UTC")));
        when(engine.job("p1")).thenReturn(Optional.empty());
        // Margen de 30 minutos: a 31 minutos de la hora todavía vale; a 30 justos ya no
        var comfortable = in(round, "p1", java.time.Duration.ofMinutes(31), PublicationStatus.SCHEDULED);
        assertThat(handler.obsolete(aiJob(comfortable, "litoques"))).isFalse();
        var exact = in(round, "p1", java.time.Duration.ofMinutes(30), PublicationStatus.SCHEDULED);
        assertThat(exact.scheduledAt()).isEqualTo(round.plus(java.time.Duration.ofMinutes(30)));
        assertThat(handler.obsolete(aiJob(exact, "litoques"))).isTrue();
        var late = in(round, "p1", java.time.Duration.ofMinutes(-5), PublicationStatus.SCHEDULED);
        assertThat(handler.obsolete(aiJob(late, "litoques"))).isTrue();
    }

    private static tools.jackson.databind.JsonNode json(String text) { return JsonMapper.builder().build().readTree(text); }

    @Test
    void theResultOfClaudeMustSayItWasScheduledWithAnIsoTimeCloseToTheRequestedOne() {
        var handler = handler();
        var p = in("p1", java.time.Duration.ofDays(2), PublicationStatus.SCHEDULED);
        var job = aiJob(p, "litoques");
        when(engine.scheduled(anyString(), anyString(), any(), any())).thenReturn("Programada en Publer");
        String at = p.scheduledAt().toString();
        var empty = json("{}");
        var assertThatThrown = (java.util.function.Function<String, Throwable>) text ->
                org.assertj.core.api.Assertions.catchThrowable(() -> handler.apply(job, json(text), empty));

        assertThat(assertThatThrown.apply("{\"scheduled\":false,\"scheduled_for\":\"" + at + "\"}")).hasMessageContaining("Falta «outputs.scheduled: true»");
        assertThat(assertThatThrown.apply("{\"scheduled\":true}")).hasMessageContaining("Falta «outputs.scheduled_for»");
        assertThat(assertThatThrown.apply("{\"scheduled\":true,\"scheduled_for\":\"   \"}")).hasMessageContaining("Falta «outputs.scheduled_for»");
        assertThat(assertThatThrown.apply("{\"scheduled\":true,\"scheduled_for\":\"mañana\"}")).hasMessageContaining("no es una fecha ISO 8601 con zona: mañana");
        // Un minuto justo de diferencia, por delante o por detrás, vale; un segundo más, no
        for (long seconds : new long[] {60, -60, 0}) {
            assertThat(handler.apply(job, json("{\"scheduled\":true,\"scheduled_for\":\"" + p.scheduledAt().plusSeconds(seconds) + "\"}"), empty))
                    .isEqualTo("Programada en Publer");
        }
        for (long seconds : new long[] {61, -61}) {
            assertThat(assertThatThrown.apply("{\"scheduled\":true,\"scheduled_for\":\"" + p.scheduledAt().plusSeconds(seconds) + "\"}"))
                    .hasMessageContaining("Quedó programada a otra hora");
        }
        // La publicación ya no existe
        when(queries.find("p1")).thenReturn(Optional.empty());
        assertThat(assertThatThrown.apply("{\"scheduled\":true,\"scheduled_for\":\"" + at + "\"}")).hasMessage("Ya no existe la publicación p1");
    }

    @Test
    void thePublerIdAndTheUrlGoToTheEngineOnlyIfTheyAreWritten() {
        var handler = handler();
        var p = in("p1", java.time.Duration.ofDays(2), PublicationStatus.SCHEDULED);
        var job = aiJob(p, "litoques");
        when(engine.scheduled(anyString(), anyString(), any(), any())).thenReturn("hecho");
        String at = p.scheduledAt().toString();

        handler.apply(job, json("{\"scheduled\":true,\"scheduled_for\":\"" + at + "\",\"publer_id\":\"abc\",\"url\":\"https://x/1\"}"), json("{}"));
        verify(engine).scheduled("p1", "t-1", "abc", "https://x/1");

        handler.apply(job, json("{\"scheduled\":true,\"scheduled_for\":\"" + at + "\",\"publer_id\":\" \",\"url\":\"\"}"), json("{}"));
        verify(engine).scheduled("p1", "t-1", null, null);
    }

    @Test
    void ifTheFailureOrTheCancellationReachesTheOrderTheEngineIsTold() {
        var handler = handler();
        var p = in("p1", java.time.Duration.ofDays(2), PublicationStatus.SCHEDULED);
        var job = aiJob(p, "litoques");

        handler.onFailed(job, "Chrome no responde");
        verify(engine).routeFailed("p1", "t-1", "Chrome no responde");
        handler.onCancelled(job, "ya no hace falta");
        verify(engine).taskCancelled("p1", "t-1", "ya no hace falta");
    }
}
