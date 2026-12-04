package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.platform.AppModeHolder;
import com.socialhub.platform.DomainException;
import com.socialhub.platform.NotFoundException;
import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.production.domain.events.ProductionEvents.ReviewApproved;
import com.socialhub.production.domain.events.ProductionEvents.SwitchedToManual;
import com.socialhub.production.domain.events.ProductionEvents.TaskCancelledByHand;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.PublishingCommands.GeneratedFile;
import com.socialhub.publishing.PublishingCommands.SoundChoice;
import com.socialhub.publishing.PublishingCommands.Texts;
import com.socialhub.publishing.PublishingCommands.TextsOutcome;
import com.socialhub.publishing.PublishingQueries.MoveReason;
import com.socialhub.publishing.PublishingQueries.SlotProposal;
import com.socialhub.publishing.domain.EditorialCorrection;
import com.socialhub.publishing.domain.EditorialMemoryKind;
import com.socialhub.publishing.domain.EditorialMemoryRepository;
import com.socialhub.publishing.domain.EditorialRejection;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationFile;
import com.socialhub.publishing.domain.PublicationSound;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.RejectionReason;
import com.socialhub.settings.FixedMargin;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InOrder;

/**
 * Los casos de uso de las publicaciones sin Spring: repositorios en memoria y dobles para lo que pesa (calidad, huecos
 * libres, el motor y el modo demo). Lo que se comprueba es lo que queda guardado, lo que se avisa a la pantalla y lo que
 * se le pide al motor.
 */
class PublishingServiceUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");

    @TempDir Path folder;

    private final EngineHarness.InMemoryPublications publications = new EngineHarness.InMemoryPublications();
    private final EngineHarness.InMemoryFiles files = new EngineHarness.InMemoryFiles();
    private final List<Object> events = new ArrayList<>();
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final AppModeHolder mode = mock(AppModeHolder.class);
    private final QualityService quality = mock(QualityService.class);
    private final EditorialMemoryRepository memory = mock(EditorialMemoryRepository.class);
    private final PublishingEngine engine = mock(PublishingEngine.class);
    private final PublicationInsights insights = mock(PublicationInsights.class);
    private PublishingService service;

    @BeforeEach
    void setUp() {
        when(promotions.brandOf("promo")).thenReturn("brand");
        when(promotions.driveFolders("promo")).thenReturn(List.of(folder.toString()));
        service = new PublishingService(publications, events::add, promotions, mode, Clock.fixed(NOW, ZoneOffset.UTC), files,
                quality, memory, engine, insights, FixedMargin.of(Duration.ofMinutes(30), Duration.ofMinutes(90)));
    }

    // ------------------------------------------------------------------ Apoyo

    private Publication.Details details(Platform platform, LocalDate day, String caption, String hashtags) {
        return new Publication.Details(platform, "Reel", "Poema", day, LocalTime.of(18, 0), "Europe/Madrid", "Publer", "nota", caption,
                hashtags);
    }

    private Publication put(String id, PublicationStatus status) { return put(id, status, Platform.INSTAGRAM, Duration.ofDays(3)); }

    private Publication put(String id, PublicationStatus status, Platform platform, Duration in) {
        var local = NOW.plus(in).atZone(MADRID);
        Publication p = Publication.builder().id(id).promotionId("promo").platform(platform).type("Reel").title("Poema")
                .scheduledOn(LocalDate.from(local)).scheduledTime(LocalTime.from(local).withSecond(0).withNano(0)).status(status)
                .caption("Texto").hashtags("#a").build();
        publications.put(p);
        return p;
    }

    private Publication saved(String id) { return publications.byId.get(id); }

    private FactoryChanged changed(String id) { return new FactoryChanged("publication", id); }

    private Path regular(String name) throws IOException { return Files.writeString(folder.resolve(name), "x"); }

    // ------------------------------------------------------------------ Alta

    @Test
    void aNewPublicationGetsTheDateAndNetworkAsItsIdentifierAndASuffixIfItIsTaken() {
        LocalDate day = LocalDate.of(2026, 12, 10);
        Publication first = service.create("promo", details(Platform.INSTAGRAM, day, "T", null), PublicationStatus.IDEA);
        Publication second = service.create("promo", details(Platform.INSTAGRAM, day, "T", null), PublicationStatus.IDEA);
        Publication third = service.create("promo", details(Platform.INSTAGRAM, day, "T", null), PublicationStatus.DRAFT);
        Publication tiktok = service.create("promo", details(Platform.TIKTOK, day, "T", null), PublicationStatus.PROPOSAL);

        assertThat(first.getId()).isEqualTo("2026-12-10-instagram");
        assertThat(second.getId()).isEqualTo("2026-12-10-instagram-2");
        assertThat(third.getId()).isEqualTo("2026-12-10-instagram-3");
        assertThat(tiktok.getId()).isEqualTo("2026-12-10-tiktok");
        assertThat(saved("2026-12-10-instagram-3").getStatus()).isEqualTo(PublicationStatus.DRAFT);
        assertThat(publications.saves).isEqualTo(4);
        assertThat(events).containsExactly(changed("2026-12-10-instagram"), changed("2026-12-10-instagram-2"),
                changed("2026-12-10-instagram-3"), changed("2026-12-10-tiktok"));
        verify(promotions, org.mockito.Mockito.times(4)).requirePromotion("promo");
    }

    @Test
    void aNewPublicationRemembersWhetherItWasCreatedInDemoMode() {
        when(mode.isDemo()).thenReturn(true);
        assertThat(service.create("promo", details(Platform.INSTAGRAM, LocalDate.of(2026, 12, 10), "T", null), PublicationStatus.IDEA)
                .isDemo()).isTrue();
        when(mode.isDemo()).thenReturn(false);
        assertThat(service.create("promo", details(Platform.INSTAGRAM, LocalDate.of(2026, 12, 11), "T", null), PublicationStatus.IDEA)
                .isDemo()).isFalse();
    }

    @Test
    void nothingIsCreatedForAPromotionThatDoesNotExistOrWithAStateNotAllowedAtTheStart() {
        doThrow(new NotFoundException("No existe la promoción x")).when(promotions).requirePromotion("x");
        assertThatThrownBy(() -> service.create("x", details(Platform.INSTAGRAM, LocalDate.of(2026, 12, 10), "T", null), PublicationStatus.IDEA))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.create("promo", details(Platform.INSTAGRAM, LocalDate.of(2026, 12, 10), "T", null),
                PublicationStatus.APPROVED)).isInstanceOf(IllegalArgumentException.class);
        assertThat(publications.saves).isZero();
        assertThat(events).isEmpty();
    }

    // ------------------------------------------------------------------ Edición

    @Test
    void editingWithoutTouchingTheTextKeepsTheQualityAcceptances() {
        Publication p = put("p1", PublicationStatus.DRAFT);
        LocalDate day = p.getScheduledOn();
        service.update("p1", details(Platform.INSTAGRAM, day.plusDays(1), "Texto", "#a"));
        assertThat(saved("p1").getScheduledOn()).isEqualTo(day.plusDays(1));
        verify(quality, never()).invalidateAcceptances(anyString());
        assertThat(publications.saves).isEqualTo(1);
        assertThat(events).containsExactly(changed("p1"));
    }

    @Test
    void changingTheCaptionOrTheHashtagsWipesTheAcceptancesOfTheQualityChecks() {
        Publication p = put("p1", PublicationStatus.DRAFT);
        service.update("p1", details(Platform.INSTAGRAM, p.getScheduledOn(), "Otro texto", "#a"));
        verify(quality, org.mockito.Mockito.times(1)).invalidateAcceptances("p1");
        service.update("p1", details(Platform.INSTAGRAM, p.getScheduledOn(), "Otro texto", "#b"));
        verify(quality, org.mockito.Mockito.times(2)).invalidateAcceptances("p1");
    }

    @Test
    void correctingWhatClaudeProposedLeavesARecordInTheEditorialMemory() {
        Publication p = Publication.builder().id("p1").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel").title("Poema")
                .scheduledOn(LocalDate.of(2026, 12, 20)).scheduledTime(LocalTime.of(18, 0)).status(PublicationStatus.DRAFT)
                .caption("De Claude").hashtags("#c").aiCaption("De Claude").aiHashtags("#c").build();
        publications.put(p);

        service.update("p1", details(Platform.INSTAGRAM, p.getScheduledOn(), "Mío", "#m"));

        verify(memory).add(new EditorialCorrection("brand", "promo", "p1", "De Claude", "Mío", "#c", "#m", NOW));
    }

    @Test
    void editingWhatDoesNotExistOrWhatIsAlreadyScheduledIsRefused() {
        assertThatThrownBy(() -> service.update("nada", details(Platform.INSTAGRAM, LocalDate.of(2026, 12, 20), "T", null)))
                .isInstanceOf(NotFoundException.class).hasMessage("No existe la publicación nada");
        put("p2", PublicationStatus.SCHEDULED);
        assertThatThrownBy(() -> service.update("p2", details(Platform.INSTAGRAM, LocalDate.of(2026, 12, 20), "T", null)))
                .isInstanceOf(DomainException.class);
        assertThat(publications.saves).isZero();
        assertThat(events).isEmpty();
    }

    // ------------------------------------------------------------------ Cambios de estado

    @Test
    void cancellingNeedsAReasonAndNothingChangesWithout() {
        put("p1", PublicationStatus.DRAFT);
        assertThatThrownBy(() -> service.changeStatus("p1", PublicationStatus.CANCELLED))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Para cancelar una publicación indica el motivo");
        assertThat(saved("p1").getStatus()).isEqualTo(PublicationStatus.DRAFT);
        assertThat(publications.saves).isZero();
        verifyNoInteractions(memory);
    }

    @Test
    void cancellingWithAReasonLeavesItInTheEditorialMemoryWithTheNoteTrimmedOrAbsent() {
        put("p1", PublicationStatus.DRAFT);
        service.changeStatus("p1", PublicationStatus.CANCELLED, RejectionReason.TONE, "  muy seco  ");
        assertThat(saved("p1").getStatus()).isEqualTo(PublicationStatus.CANCELLED);
        verify(memory).add(new EditorialRejection("brand", "promo", "p1", EditorialMemoryKind.PUBLICATION, RejectionReason.TONE,
                "muy seco", "Poema", "Texto", NOW));

        put("p2", PublicationStatus.DRAFT);
        service.changeStatus("p2", PublicationStatus.CANCELLED, RejectionReason.REPEATED, "   ");
        verify(memory).add(new EditorialRejection("brand", "promo", "p2", EditorialMemoryKind.PUBLICATION, RejectionReason.REPEATED,
                null, "Poema", "Texto", NOW));
        put("p3", PublicationStatus.DRAFT);
        service.changeStatus("p3", PublicationStatus.CANCELLED, RejectionReason.REPEATED, null);
        verify(memory).add(new EditorialRejection("brand", "promo", "p3", EditorialMemoryKind.PUBLICATION, RejectionReason.REPEATED,
                null, "Poema", "Texto", NOW));
    }

    @Test
    void approvingOrSchedulingWithOpenQualityIssuesIsRefusedAndTheMessageCountsThem() {
        put("p1", PublicationStatus.IN_REVIEW);
        put("p2", PublicationStatus.APPROVED);
        when(quality.openIssues("p1")).thenReturn(1L);
        when(quality.openIssues("p2")).thenReturn(2L);
        assertThatThrownBy(() -> service.changeStatus("p1", PublicationStatus.APPROVED)).isInstanceOf(DomainException.class)
                .hasMessage("No pasa el control de calidad: 1 aviso sin resolver. Corrígelos o acéptalos uno a uno en la publicación.");
        assertThatThrownBy(() -> service.changeStatus("p2", PublicationStatus.SCHEDULED)).isInstanceOf(DomainException.class)
                .hasMessage("No pasa el control de calidad: 2 avisos sin resolver. Corrígelos o acéptalos uno a uno en la publicación.");
        assertThat(saved("p1").getStatus()).isEqualTo(PublicationStatus.IN_REVIEW);
        verifyNoInteractions(engine);
        assertThat(publications.saves).isZero();
    }

    @Test
    void theQualityChecksOnlyMatterWhenApprovingOrScheduling() {
        put("p1", PublicationStatus.DRAFT);
        service.changeStatus("p1", PublicationStatus.IN_REVIEW);
        service.changeStatus("p1", PublicationStatus.DRAFT);
        verify(quality, never()).openIssues(anyString());
    }

    @Test
    void schedulingStartsTheEngineWithTheMarginOfThePlatform() {
        Publication instagram = put("p1", PublicationStatus.APPROVED, Platform.INSTAGRAM, Duration.ofMinutes(60));
        service.changeStatus("p1", PublicationStatus.SCHEDULED);
        assertThat(saved("p1").getStatus()).isEqualTo(PublicationStatus.SCHEDULED);
        verify(engine).start(instagram);
        assertThat(events).containsExactly(changed("p1"));

        // Una hora no llega al margen de TikTok (90 minutos)
        put("p2", PublicationStatus.APPROVED, Platform.TIKTOK, Duration.ofMinutes(60));
        assertThatThrownBy(() -> service.changeStatus("p2", PublicationStatus.SCHEDULED)).isInstanceOf(DomainException.class);
        verify(engine, never()).start(saved("p2"));
        assertThat(saved("p2").getStatus()).isEqualTo(PublicationStatus.APPROVED);
    }

    @Test
    void leavingTheScheduledStateStopsTheEngineWithTheNewStateInTheReason() {
        Publication p = put("p1", PublicationStatus.SCHEDULED);
        service.changeStatus("p1", PublicationStatus.APPROVED);
        verify(engine).stop(p, "Raúl la ha pasado a «Aprobada»");
        verify(engine, never()).start(any());
    }

    @Test
    void inDemoModeTheEngineIsNeverTouched() {
        when(mode.isDemo()).thenReturn(true);
        put("p1", PublicationStatus.APPROVED);
        service.changeStatus("p1", PublicationStatus.SCHEDULED);
        put("p2", PublicationStatus.SCHEDULED);
        service.changeStatus("p2", PublicationStatus.APPROVED);
        verifyNoInteractions(engine);
        assertThat(saved("p1").getStatus()).isEqualTo(PublicationStatus.SCHEDULED);
        assertThat(saved("p2").getStatus()).isEqualTo(PublicationStatus.APPROVED);
    }

    @Test
    void otherChangesDoNotTouchTheEngine() {
        put("p1", PublicationStatus.IDEA);
        service.changeStatus("p1", PublicationStatus.PROPOSAL);
        verifyNoInteractions(engine);
        verifyNoInteractions(memory);
    }

    @Test
    void cancellingAScheduledOneStopsItAndRemembersTheRejection() {
        Publication p = put("p1", PublicationStatus.SCHEDULED);
        service.changeStatus("p1", PublicationStatus.CANCELLED, RejectionReason.OFF_BRAND, null);
        verify(engine).stop(p, "Raúl la ha pasado a «Cancelada»");
        verify(memory).add(any(EditorialRejection.class));
    }

    // ------------------------------------------------------------------ Siguiente hora libre

    private SlotProposal proposal(LocalDate day, LocalTime time, boolean afterEnd) {
        return new SlotProposal("p1", MoveReason.CLASH, LocalDate.of(2026, 12, 4), LocalTime.of(18, 0), day, time, "Europe/Madrid",
                true, LocalDate.of(2026, 12, 20), afterEnd, 30);
    }

    @Test
    void movingToTheNextFreeSlotNeedsRaulsConfirmation() {
        put("p1", PublicationStatus.APPROVED);
        assertThatThrownBy(() -> service.moveToFreeSlot("p1", LocalDate.of(2026, 12, 5), LocalTime.of(19, 0), false, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Hace falta la confirmación de Raúl para mover la publicación");
        verifyNoInteractions(insights);
    }

    @Test
    void ifTheFreeSlotChangedMeanwhileItAsksAgainWithTheNewOne() {
        put("p1", PublicationStatus.APPROVED);
        when(insights.proposal(saved("p1"))).thenReturn(proposal(LocalDate.of(2026, 12, 6), LocalTime.of(19, 30), false));
        assertThatThrownBy(() -> service.moveToFreeSlot("p1", LocalDate.of(2026, 12, 5), LocalTime.of(19, 30), true, false))
                .isInstanceOf(DomainException.class)
                .hasMessage("La siguiente hora libre ha cambiado (ahora es el 2026-12-06 a las 19:30). Vuelve a pedirla.");
        assertThatThrownBy(() -> service.moveToFreeSlot("p1", LocalDate.of(2026, 12, 6), LocalTime.of(19, 0), true, false))
                .isInstanceOf(DomainException.class).hasMessageContaining("ahora es el 2026-12-06 a las 19:30");
        assertThat(publications.saves).isZero();
    }

    @Test
    void movingPastTheEndOfThePromotionNeedsAnExplicitConfirmation() {
        put("p1", PublicationStatus.APPROVED);
        when(insights.proposal(saved("p1"))).thenReturn(proposal(LocalDate.of(2026, 12, 22), LocalTime.of(19, 30), true));
        assertThatThrownBy(() -> service.moveToFreeSlot("p1", LocalDate.of(2026, 12, 22), LocalTime.of(19, 30), true, false))
                .isInstanceOf(DomainException.class)
                .hasMessage("Quedaría el 2026-12-22, después del fin de la promoción (2026-12-20). Confírmalo expresamente.");

        Publication moved = service.moveToFreeSlot("p1", LocalDate.of(2026, 12, 22), LocalTime.of(19, 30), true, true);
        assertThat(moved.getScheduledOn()).isEqualTo(LocalDate.of(2026, 12, 22));
        assertThat(moved.getScheduledTime()).isEqualTo(LocalTime.of(19, 30));
    }

    @Test
    void movingToTheConfirmedSlotKeepsEverythingElseOfThePublication() {
        Publication p = put("p1", PublicationStatus.APPROVED);
        when(insights.proposal(p)).thenReturn(proposal(LocalDate.of(2026, 12, 6), LocalTime.of(19, 30), false));

        Publication moved = service.moveToFreeSlot("p1", LocalDate.of(2026, 12, 6), LocalTime.of(19, 30), true, false);

        assertThat(moved.getScheduledOn()).isEqualTo(LocalDate.of(2026, 12, 6));
        assertThat(moved.getScheduledTime()).isEqualTo(LocalTime.of(19, 30));
        assertThat(moved.getTitle()).isEqualTo("Poema");
        assertThat(moved.getType()).isEqualTo("Reel");
        assertThat(moved.getCaption()).isEqualTo("Texto");
        assertThat(moved.getHashtags()).isEqualTo("#a");
        assertThat(moved.getRoute()).isEqualTo("Publer");
        assertThat(moved.getStatus()).isEqualTo(PublicationStatus.APPROVED);
        assertThat(publications.saves).isEqualTo(1);
    }

    // ------------------------------------------------------------------ Cambiar la fecha

    @Test
    void reschedulingAScheduledOneStopsItChangesTheDateAndStartsItAgainInThatOrder() {
        Publication p = put("p1", PublicationStatus.SCHEDULED, Platform.INSTAGRAM, Duration.ofDays(3));
        LocalDate oldDay = p.getScheduledOn();
        LocalTime oldTime = p.getScheduledTime();
        LocalDate day = oldDay.plusDays(1);
        // La vía busca por la hora vieja al parar y por la nueva al arrancar: se anota la hora que lleva la publicación en cada llamada
        List<String> seen = new ArrayList<>();
        org.mockito.Mockito.doAnswer(i -> seen.add("stop " + p.getScheduledOn() + " " + p.getScheduledTime())).when(engine).stop(p, "Raúl ha cambiado la fecha");
        org.mockito.Mockito.doAnswer(i -> seen.add("start " + p.getScheduledOn() + " " + p.getScheduledTime())).when(engine).start(p);

        service.reschedule("p1", day, LocalTime.of(20, 0));

        InOrder order = inOrder(engine);
        order.verify(engine).requireNotScheduledInPubler("p1");
        order.verify(engine).stop(p, "Raúl ha cambiado la fecha");
        order.verify(engine).start(p);
        assertThat(seen).containsExactly("stop " + oldDay + " " + oldTime, "start " + day + " 20:00");
        assertThat(saved("p1").getScheduledOn()).isEqualTo(day);
        assertThat(saved("p1").getScheduledTime()).isEqualTo(LocalTime.of(20, 0));
        assertThat(saved("p1").getStatus()).isEqualTo(PublicationStatus.SCHEDULED);
        assertThat(events).containsExactly(changed("p1"));
    }

    @Test
    void ifTheEngineRefusesBecauseItIsInPublerNothingChanges() {
        Publication p = put("p1", PublicationStatus.SCHEDULED);
        doThrow(new DomainException("Está en Publer")).when(engine).requireNotScheduledInPubler("p1");
        LocalDate before = p.getScheduledOn();
        assertThatThrownBy(() -> service.reschedule("p1", before.plusDays(1), LocalTime.of(20, 0))).isInstanceOf(DomainException.class);
        verify(engine, never()).stop(any(), anyString());
        assertThat(saved("p1").getScheduledOn()).isEqualTo(before);
        assertThat(publications.saves).isZero();
    }

    @Test
    void reschedulingRespectsTheMarginOfThePlatformAndChecksBeforeStoppingAnything() {
        // TikTok: 90 minutos de margen; la nueva hora queda a una hora de ahora
        Publication p = put("p1", PublicationStatus.SCHEDULED, Platform.TIKTOK, Duration.ofDays(3));
        LocalDate before = p.getScheduledOn();
        LocalTime beforeTime = p.getScheduledTime();
        var soon = NOW.plus(Duration.ofMinutes(60)).atZone(MADRID);
        assertThatThrownBy(() -> service.reschedule("p1", LocalDate.from(soon), LocalTime.from(soon))).isInstanceOf(DomainException.class);
        verify(engine, never()).stop(any(), anyString());
        verify(engine, never()).start(any());
        assertThat(p.getScheduledOn()).isEqualTo(before);
        assertThat(p.getScheduledTime()).isEqualTo(beforeTime);
        // En Instagram (30 minutos) esa misma hora sí vale
        Publication ig = put("p2", PublicationStatus.SCHEDULED, Platform.INSTAGRAM, Duration.ofDays(3));
        service.reschedule("p2", LocalDate.from(soon), LocalTime.from(soon));
        verify(engine).start(ig);
    }

    @Test
    void inDemoModeOrWhenNotScheduledTheEngineIsLeftAlone() {
        when(mode.isDemo()).thenReturn(true);
        Publication p = put("p1", PublicationStatus.SCHEDULED);
        service.reschedule("p1", p.getScheduledOn().plusDays(1), LocalTime.of(20, 0));
        verify(engine, never()).stop(any(), anyString());
        verify(engine, never()).start(any());
        // Demo o no, una aprobada tampoco pasa por el motor
        when(mode.isDemo()).thenReturn(false);
        Publication approved = put("p2", PublicationStatus.APPROVED);
        service.reschedule("p2", approved.getScheduledOn().plusDays(1), LocalTime.of(20, 0));
        verify(engine, never()).requireNotScheduledInPubler("p2");
        verify(engine, never()).stop(any(), anyString());
        assertThat(saved("p2").getScheduledOn()).isEqualTo(approved.getScheduledOn());
    }

    @Test
    void theManualPublicationFlagDisappearsOnceTheNewDateHasMargin() {
        Publication p = Publication.builder().id("p1").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel").title("Poema")
                .scheduledOn(LocalDate.of(2026, 12, 1)).scheduledTime(LocalTime.of(10, 0)).status(PublicationStatus.APPROVED)
                .flag(PublishingService.MANUAL_FLAG).build();
        publications.put(p);
        // Con la hora a 10 minutos de ahora no hay margen: la marca se queda
        var close = NOW.plus(Duration.ofMinutes(10)).atZone(MADRID);
        service.reschedule("p1", LocalDate.from(close), LocalTime.from(close));
        assertThat(saved("p1").getFlag()).isEqualTo(PublishingService.MANUAL_FLAG);
        // Con margen de sobra, desaparece
        var far = NOW.plus(Duration.ofDays(2)).atZone(MADRID);
        service.reschedule("p1", LocalDate.from(far), LocalTime.from(far));
        assertThat(saved("p1").getFlag()).isNull();
    }

    @Test
    void anotherFlagIsNotTouchedByReschedulingAndTheMarginIsExactlyThePlatforms() {
        Publication p = Publication.builder().id("p1").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel").title("Poema")
                .scheduledOn(LocalDate.of(2026, 12, 1)).scheduledTime(LocalTime.of(10, 0)).status(PublicationStatus.APPROVED)
                .flag("Otra incidencia").build();
        publications.put(p);
        var far = NOW.plus(Duration.ofDays(2)).atZone(MADRID);
        service.reschedule("p1", LocalDate.from(far), LocalTime.from(far));
        assertThat(saved("p1").getFlag()).isEqualTo("Otra incidencia");

        Publication flagged = Publication.builder().id("p2").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel").title("Poema")
                .scheduledOn(LocalDate.of(2026, 12, 1)).scheduledTime(LocalTime.of(10, 0)).status(PublicationStatus.APPROVED)
                .flag(PublishingService.MANUAL_FLAG).build();
        publications.put(flagged);
        // Justo a 30 minutos (el margen de Instagram) ya hay margen
        var exact = NOW.plus(Duration.ofMinutes(30)).atZone(MADRID);
        service.reschedule("p2", LocalDate.from(exact), LocalTime.from(exact));
        assertThat(saved("p2").getFlag()).isNull();
    }

    // ------------------------------------------------------------------ Incidencias

    @Test
    void clearingAFlagThatIsNotThereDoesNothing() {
        put("p1", PublicationStatus.DRAFT);
        service.clearFlag("p1");
        assertThat(publications.saves).isZero();
        assertThat(events).isEmpty();
    }

    @Test
    void clearingAFlagRemovesItSavesAndTellsTheScreen() {
        Publication p = put("p1", PublicationStatus.DRAFT);
        p.flag("Algo pasó");
        service.clearFlag("p1");
        assertThat(saved("p1").getFlag()).isNull();
        assertThat(publications.saves).isEqualTo(1);
        assertThat(events).containsExactly(changed("p1"));
        assertThatThrownBy(() -> service.clearFlag("nada")).isInstanceOf(NotFoundException.class);
    }

    // ------------------------------------------------------------------ Archivos a mano

    @Test
    void attachingByHandStoresTheRealPathOfAFileInsideThePromotionFolders() throws IOException {
        put("p1", PublicationStatus.DRAFT);
        Path file = regular("a.mp4");

        PublicationFile attached = service.attachManually("p1", file.toString());

        assertThat(attached.path()).isEqualTo(file.toRealPath().toString());
        assertThat(attached.origin()).isEqualTo(PublicationFile.Origin.MANUAL);
        assertThat(attached.addedAt()).isEqualTo(NOW);
        assertThat(files.files("p1")).containsExactly(attached);
        verify(quality).invalidateAcceptances("p1");
        assertThat(events).containsExactly(changed("p1"));
    }

    @Test
    void attachingTheSameFileTwiceIsRefused() throws IOException {
        put("p1", PublicationStatus.DRAFT);
        Path file = regular("a.mp4");
        service.attachManually("p1", file.toString());
        assertThatThrownBy(() -> service.attachManually("p1", file.toString()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Ese archivo ya está asociado");
        assertThat(files.files("p1")).hasSize(1);
        verify(quality, org.mockito.Mockito.times(1)).invalidateAcceptances("p1");
    }

    @Test
    void aScheduledOneDoesNotAcceptFilesAndNothingIsChecked() throws IOException {
        put("p1", PublicationStatus.SCHEDULED);
        Path file = regular("a.mp4");
        assertThatThrownBy(() -> service.attachManually("p1", file.toString())).isInstanceOf(DomainException.class);
        assertThat(files.files("p1")).isEmpty();
        verifyNoInteractions(quality);
    }

    @Test
    void thePathMustBeAbsoluteExistAndBeAFile() throws IOException {
        put("p1", PublicationStatus.DRAFT);
        assertThatThrownBy(() -> service.attachManually("p1", "a.mp4")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("La ruta del archivo debe ser completa: a.mp4");
        String missing = folder.resolve("no-esta.mp4").toString();
        assertThatThrownBy(() -> service.attachManually("p1", missing)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No existe el archivo " + missing);
        assertThatThrownBy(() -> service.attachManually("p1", "/a\0b")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No existe el archivo /a\0b");
        Path dir = Files.createDirectory(folder.resolve("subcarpeta"));
        assertThatThrownBy(() -> service.attachManually("p1", dir.toString())).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No es un archivo: " + dir);
        assertThat(files.files("p1")).isEmpty();
    }

    @Test
    void aFileOutsideThePromotionFoldersIsRefusedEvenThroughDotsOrLinks(@TempDir Path outside) throws IOException {
        put("p1", PublicationStatus.DRAFT);
        Path secret = Files.writeString(outside.resolve("secreto.mp4"), "x");
        assertThatThrownBy(() -> service.attachManually("p1", secret.toString())).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El archivo está fuera de las carpetas de la promoción: " + secret);
        String dots = folder + "/../" + outside.getFileName() + "/secreto.mp4";
        // Para que «..» llegue a la carpeta de fuera, las dos deben colgar del mismo padre
        if (folder.getParent().equals(outside.getParent())) {
            assertThatThrownBy(() -> service.attachManually("p1", dots)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageStartingWith("El archivo está fuera de las carpetas de la promoción");
        }
        assertThat(files.files("p1")).isEmpty();
        Path link = null;
        try {
            link = Files.createSymbolicLink(folder.resolve("enlace.mp4"), secret);
        } catch (UnsupportedOperationException | java.nio.file.FileSystemException e) {
            // Windows sin permiso para crear enlaces: se prueba solo el resto
        }
        if (link != null) {
            Path created = link;
            assertThatThrownBy(() -> service.attachManually("p1", created.toString())).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageStartingWith("El archivo está fuera de las carpetas de la promoción");
            assertThat(files.files("p1")).isEmpty();
        }
    }

    @Test
    void aFolderThatIsNotAvailableOnThisComputerIsIgnoredAndTheOthersStillCount() throws IOException {
        put("p1", PublicationStatus.DRAFT);
        when(promotions.driveFolders("promo")).thenReturn(List.of(folder.resolve("no-existe").toString(), "\0", folder.toString()));
        Path file = regular("a.mp4");
        assertThat(service.attachManually("p1", file.toString()).path()).isEqualTo(file.toRealPath().toString());
        // Sin ninguna carpeta disponible, nada está dentro
        when(promotions.driveFolders("promo")).thenReturn(List.of(folder.resolve("no-existe").toString()));
        Path other = regular("b.mp4");
        assertThatThrownBy(() -> service.attachManually("p1", other.toString())).isInstanceOf(IllegalArgumentException.class);
    }

    // ------------------------------------------------------------------ Archivos generados

    @Test
    void generatedFilesAreAttachedOnceAndOnlyTheNewOnesCount() throws IOException {
        put("p1", PublicationStatus.DRAFT);
        Path a = regular("a.png");
        Path b = regular("b.png");

        assertThat(service.attachGenerated("promo", "p1", List.of(a, b))).isEqualTo(2);
        assertThat(files.files("p1")).extracting(PublicationFile::origin).containsOnly(PublicationFile.Origin.SPEC);
        verify(quality, org.mockito.Mockito.times(1)).invalidateAcceptances("p1");
        assertThat(service.attachGenerated("promo", "p1", List.of(a, b))).isZero();
        verify(quality, org.mockito.Mockito.times(1)).invalidateAcceptances("p1");
        assertThat(files.files("p1")).hasSize(2);
        assertThat(events).containsExactly(changed("p1"), changed("p1"));
    }

    @Test
    void generatedPiecesKeepTheirPageAndSourceName() throws IOException {
        put("p1", PublicationStatus.DRAFT);
        Path a = regular("a.png");
        service.attachGeneratedPieces("promo", "p1", List.of(new GeneratedFile(a, 3, "libro.pdf")), null);
        PublicationFile stored = files.files("p1").getFirst();
        assertThat(stored.page()).isEqualTo(3);
        assertThat(stored.sourceName()).isEqualTo("libro.pdf");
        assertThat(stored.addedAt()).isEqualTo(NOW);
    }

    @Test
    void generatedFilesOfAnotherPromotionAreRefused() {
        put("p1", PublicationStatus.DRAFT);
        assertThatThrownBy(() -> service.attachGenerated("otra", "p1", List.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("La publicación p1 no es de esta promoción");
    }

    @Test
    void ifItIsAlreadyScheduledOrPublishedNothingIsAttachedAndNobodyIsTold() throws IOException {
        Path a = regular("a.png");
        for (PublicationStatus status : List.of(PublicationStatus.SCHEDULED, PublicationStatus.PUBLISHING)) {
            put("p1", status);
            assertThat(service.attachGenerated("promo", "p1", List.of(a))).isZero();
        }
        Publication published = Publication.builder().id("p2").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel").title("Poema")
                .scheduledOn(LocalDate.of(2026, 12, 1)).scheduledTime(LocalTime.of(10, 0)).status(PublicationStatus.PUBLISHED)
                .confirmation("Vista").build();
        publications.put(published);
        assertThat(service.attachGenerated("promo", "p2", List.of(a))).isZero();
        assertThat(files.byPublication).isEmpty();
        assertThat(events).isEmpty();
        verifyNoInteractions(quality);
    }

    @Test
    void theSoundOfTheSpecIsOnlyAppliedWhenTheOneThereIsNoSound() throws IOException {
        Publication p = put("p1", PublicationStatus.DRAFT);
        Path a = regular("a.png");

        service.attachGeneratedPieces("promo", "p1", List.of(new GeneratedFile(a, null, null)), new SoundChoice("litoques_track", "Tema"));
        assertThat(saved("p1").getSound()).isEqualTo(PublicationSound.of("litoques_track", "Tema"));
        assertThat(publications.saves).isEqualTo(1);

        // Ya tiene sonido elegido: el del spec se ignora y no se guarda
        service.attachGeneratedPieces("promo", "p1", List.of(), new SoundChoice("network", "Otro"));
        assertThat(saved("p1").getSound()).isEqualTo(PublicationSound.of("litoques_track", "Tema"));
        assertThat(publications.saves).isEqualTo(1);
    }

    @Test
    void withoutASoundInTheSpecNothingIsSavedAndNothingIsInvalidatedIfNothingWasAdded() {
        put("p1", PublicationStatus.DRAFT);
        assertThat(service.attachGeneratedPieces("promo", "p1", List.of(), null)).isZero();
        assertThat(publications.saves).isZero();
        verifyNoInteractions(quality);
        assertThat(events).containsExactly(changed("p1"));
    }

    // ------------------------------------------------------------------ Sonido y archivos

    @Test
    void chosenSoundIsSavedAndAnnouncedButNotWhileScheduled() {
        put("p1", PublicationStatus.DRAFT);
        Publication p = service.setSound("p1", "network", "Tema del mes");
        assertThat(p.getSound()).isEqualTo(PublicationSound.of("network", "Tema del mes"));
        assertThat(publications.saves).isEqualTo(1);
        assertThat(events).containsExactly(changed("p1"));
        put("p2", PublicationStatus.SCHEDULED);
        assertThatThrownBy(() -> service.setSound("p2", "none", null)).isInstanceOf(DomainException.class);
    }

    @Test
    void detachingRemovesTheAssociationAndTheAcceptances() throws IOException {
        put("p1", PublicationStatus.DRAFT);
        Path file = regular("a.mp4");
        PublicationFile attached = service.attachManually("p1", file.toString());
        events.clear();

        service.detach("p1", attached.path());

        assertThat(files.files("p1")).isEmpty();
        verify(quality, org.mockito.Mockito.times(2)).invalidateAcceptances("p1");
        assertThat(events).containsExactly(changed("p1"));
        assertThatThrownBy(() -> service.detach("p1", attached.path())).isInstanceOf(NotFoundException.class)
                .hasMessage("Ese archivo no está asociado");
        put("p2", PublicationStatus.SCHEDULED);
        assertThatThrownBy(() -> service.detach("p2", "x")).isInstanceOf(DomainException.class);
    }

    // ------------------------------------------------------------------ Textos propuestos

    @Test
    void aProposalForAPublicationWithoutOwnTextIsSavedAsTheProposalOfClaude() {
        Publication p = Publication.builder().id("p1").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel").title("Poema")
                .scheduledOn(LocalDate.of(2026, 12, 20)).scheduledTime(LocalTime.of(18, 0)).status(PublicationStatus.DRAFT).build();
        publications.put(p);

        TextsOutcome outcome = service.applyTexts("promo", List.of(new Texts("p1", "Nuevo", "#n")), false);

        assertThat(outcome).isEqualTo(new TextsOutcome(List.of(), List.of()));
        assertThat(saved("p1").getCaption()).isEqualTo("Nuevo");
        assertThat(saved("p1").getHashtags()).isEqualTo("#n");
        assertThat(saved("p1").hasOwnText()).isFalse();
        verify(quality).invalidateAcceptances("p1");
        assertThat(events).containsExactly(changed("p1"));
    }

    @Test
    void whenRaulAlreadyWroteHisOwnTextTheProposalGoesToTheFlagInstead() {
        put("p1", PublicationStatus.DRAFT);
        TextsOutcome outcome = service.applyTexts("promo", List.of(new Texts("p1", "Propuesta", "#p")), false);

        assertThat(outcome).isEqualTo(new TextsOutcome(List.of("p1"), List.of()));
        assertThat(saved("p1").getCaption()).isEqualTo("Texto");
        assertThat(saved("p1").getFlag()).isEqualTo(PublishingService.SUGGESTION_FLAG + ": «Propuesta» #p");
        verify(quality, never()).invalidateAcceptances(anyString());
        assertThat(publications.saves).isEqualTo(1);
        assertThat(events).containsExactly(changed("p1"));
    }

    @Test
    void theSuggestionLeavesOutBlankHashtagsAppendsToOtherFlagsAndReplacesAnOlderSuggestion() {
        Publication p = put("p1", PublicationStatus.DRAFT);
        p.flag("Otra incidencia");
        service.applyTexts("promo", List.of(new Texts("p1", "Propuesta", "  ")), false);
        assertThat(saved("p1").getFlag()).isEqualTo("Otra incidencia · " + PublishingService.SUGGESTION_FLAG + ": «Propuesta»");

        p.flag(PublishingService.SUGGESTION_FLAG + ": «Vieja»");
        service.applyTexts("promo", List.of(new Texts("p1", "Nueva", "#n")), false);
        assertThat(saved("p1").getFlag()).isEqualTo(PublishingService.SUGGESTION_FLAG + ": «Nueva» #n");
    }

    @Test
    void whenAskedByHandRaulsTextIsReplacedAndCanBeRecovered() {
        put("p1", PublicationStatus.DRAFT);
        TextsOutcome outcome = service.applyTexts("promo", List.of(new Texts("p1", "De Claude", "#c")), true);

        assertThat(outcome).isEqualTo(new TextsOutcome(List.of(), List.of("p1")));
        assertThat(saved("p1").getCaption()).isEqualTo("De Claude");
        assertThat(saved("p1").getHashtags()).isEqualTo("#c");
        verify(quality).invalidateAcceptances("p1");

        Publication restored = service.restorePreviousText("p1");
        assertThat(restored.getCaption()).isEqualTo("Texto");
        assertThat(restored.getHashtags()).isEqualTo("#a");
        verify(quality, org.mockito.Mockito.times(2)).invalidateAcceptances("p1");
        assertThat(publications.saves).isEqualTo(2);
        assertThat(events).containsExactly(changed("p1"), changed("p1"));
    }

    @Test
    void severalProposalsAreSplitByWhatEachOneHad() {
        put("p1", PublicationStatus.DRAFT);
        Publication empty = Publication.builder().id("p2").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel").title("Otro")
                .scheduledOn(LocalDate.of(2026, 12, 20)).scheduledTime(LocalTime.of(18, 0)).status(PublicationStatus.DRAFT).build();
        publications.put(empty);

        TextsOutcome outcome = service.applyTexts("promo", List.of(new Texts("p1", "A", "#a2"), new Texts("p2", "B", "#b")), false);

        assertThat(outcome).isEqualTo(new TextsOutcome(List.of("p1"), List.of()));
        assertThat(saved("p2").getCaption()).isEqualTo("B");
        assertThat(publications.saves).isEqualTo(2);
        assertThat(events).containsExactly(changed("p1"), changed("p2"));
    }

    @Test
    void ifAnyPublicationIsNotValidNothingIsChangedForTheOthers() {
        put("p1", PublicationStatus.DRAFT);
        Publication other = put("p2", PublicationStatus.DRAFT);
        publications.byId.put("p3", Publication.builder().id("p3").promotionId("otra").platform(Platform.INSTAGRAM).type("Reel")
                .title("Ajena").scheduledOn(LocalDate.of(2026, 12, 20)).scheduledTime(LocalTime.of(18, 0))
                .status(PublicationStatus.DRAFT).build());
        assertThatThrownBy(() -> service.applyTexts("promo", List.of(new Texts("p1", "A", "#a"), new Texts("p3", "B", "#b")), true))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("La publicación p3 no es de esta promoción");
        assertThat(saved("p1").getCaption()).isEqualTo("Texto");
        assertThat(publications.saves).isZero();
        assertThat(events).isEmpty();
        assertThat(other.getCaption()).isEqualTo("Texto");
        assertThatThrownBy(() -> service.applyTexts("promo", List.of(new Texts("nada", "A", "#a")), false)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void textsAreRefusedForOnesAlreadyBeingPublishedOrPublished() {
        put("p1", PublicationStatus.PUBLISHING);
        assertThatThrownBy(() -> service.applyTexts("promo", List.of(new Texts("p1", "A", "#a")), false))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("La publicación p1 ya se está publicando o está publicada");
        Publication published = Publication.builder().id("p2").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel").title("Poema")
                .scheduledOn(LocalDate.of(2026, 12, 1)).scheduledTime(LocalTime.of(10, 0)).status(PublicationStatus.PUBLISHED)
                .confirmation("Vista").build();
        publications.put(published);
        assertThatThrownBy(() -> service.applyTexts("promo", List.of(new Texts("p2", "A", "#a")), false))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("La publicación p2 ya se está publicando o está publicada");
    }

    @Test
    void discardingTheTextLeavesTheDiscardedOneInTheEditorialMemory() {
        put("p1", PublicationStatus.DRAFT);

        Publication p = service.discardTexts("p1", RejectionReason.TONE, " demasiado largo ");

        assertThat(p.getCaption()).isNull();
        assertThat(p.getHashtags()).isNull();
        verify(memory).add(new EditorialRejection("brand", "promo", "p1", EditorialMemoryKind.TEXT, RejectionReason.TONE,
                "demasiado largo", "Poema", "Texto\n#a", NOW));
        verify(quality).invalidateAcceptances("p1");
        assertThat(publications.saves).isEqualTo(1);
        assertThat(events).containsExactly(changed("p1"));
    }

    @Test
    void discardingWithoutANoteStoresNoNote() {
        put("p1", PublicationStatus.DRAFT);
        service.discardTexts("p1", RejectionReason.REPEATED, null);
        verify(memory).add(new EditorialRejection("brand", "promo", "p1", EditorialMemoryKind.TEXT, RejectionReason.REPEATED, null,
                "Poema", "Texto\n#a", NOW));
    }

    // ------------------------------------------------------------------ Lo que pasa en producción

    @Test
    void anApprovedReviewMovesTheReviewedOnesToApprovedAsClaudeAndTellsTheScreen() {
        put("p1", PublicationStatus.IN_REVIEW);
        put("p2", PublicationStatus.IN_REVIEW);
        put("p3", PublicationStatus.DRAFT);
        Publication elsewhere = Publication.builder().id("p4").promotionId("otra").platform(Platform.INSTAGRAM).type("Reel").title("Ajena")
                .scheduledOn(LocalDate.of(2026, 12, 20)).scheduledTime(LocalTime.of(18, 0)).status(PublicationStatus.IN_REVIEW).build();
        publications.put(elsewhere);

        service.on(new ReviewApproved("t-1", "promo"));

        assertThat(saved("p1").getStatus()).isEqualTo(PublicationStatus.APPROVED);
        assertThat(saved("p2").getStatus()).isEqualTo(PublicationStatus.APPROVED);
        assertThat(saved("p3").getStatus()).isEqualTo(PublicationStatus.DRAFT);
        assertThat(saved("p4").getStatus()).isEqualTo(PublicationStatus.IN_REVIEW);
        assertThat(publications.historyOf("p1")).extracting(Publication.StatusChange::actor).containsExactly(Publication.ACTOR_CLAUDE);
        assertThat(events).containsExactly(new FactoryChanged("publication", null));
    }

    @Test
    void aReviewWithoutAPromotionDoesNothing() {
        put("p1", PublicationStatus.IN_REVIEW);
        service.on(new ReviewApproved("t-1", null));
        assertThat(saved("p1").getStatus()).isEqualTo(PublicationStatus.IN_REVIEW);
        assertThat(publications.saves).isZero();
        assertThat(events).isEmpty();
    }

    @Test
    void oneWithOpenQualityIssuesIsNotApprovedByItselfAndGetsAFlag() {
        put("p1", PublicationStatus.IN_REVIEW);
        put("p2", PublicationStatus.IN_REVIEW);
        when(quality.openIssues("p1")).thenReturn(1L);

        service.on(new ReviewApproved("t-1", "promo"));

        assertThat(saved("p1").getStatus()).isEqualTo(PublicationStatus.IN_REVIEW);
        assertThat(saved("p1").getFlag()).isEqualTo(PublishingService.QUALITY_FLAG);
        assertThat(saved("p2").getStatus()).isEqualTo(PublicationStatus.APPROVED);
        assertThat(saved("p2").getFlag()).isNull();
        assertThat(publications.saves).isEqualTo(2);
        assertThat(events).hasSize(1);
    }

    @Test
    void ifNoneCouldBeApprovedTheScreenIsNotTold() {
        put("p1", PublicationStatus.IN_REVIEW);
        when(quality.openIssues("p1")).thenReturn(3L);
        service.on(new ReviewApproved("t-1", "promo"));
        assertThat(events).isEmpty();
        service.on(new ReviewApproved("t-2", "vacia"));
        assertThat(events).isEmpty();
    }

    @Test
    void whenSchedulingFailsAndGoesManualThePublicationsWithAnIncidenceSayThatInTheirFlag() {
        Publication flagged = put("p1", PublicationStatus.APPROVED);
        flagged.flag("Falló algo");
        put("p2", PublicationStatus.APPROVED);
        Publication elsewhere = Publication.builder().id("p3").promotionId("otra").platform(Platform.INSTAGRAM).type("Reel").title("Ajena")
                .scheduledOn(LocalDate.of(2026, 12, 20)).scheduledTime(LocalTime.of(18, 0)).status(PublicationStatus.APPROVED)
                .flag("Otra").build();
        publications.put(elsewhere);

        service.on(new SwitchedToManual("t-1", "promo"));

        assertThat(saved("p1").getFlag()).isEqualTo(PublishingService.MANUAL_FLAG);
        assertThat(saved("p2").getFlag()).isNull();
        assertThat(saved("p3").getFlag()).isEqualTo("Otra");
        assertThat(publications.saves).isEqualTo(1);
        assertThat(events).containsExactly(new FactoryChanged("publication", null));
    }

    @Test
    void goingManualWithoutAPromotionDoesNothingAndWithOneAlwaysTellsTheScreen() {
        service.on(new SwitchedToManual("t-1", null));
        assertThat(events).isEmpty();
        service.on(new SwitchedToManual("t-1", "promo"));
        assertThat(events).containsExactly(new FactoryChanged("publication", null));
    }

    @Test
    void whenRaulCancelsTheDeleteOrderByHandThePublicationBecomesDeleteItByHand() {
        String type = AiRequestType.PUBLER_CANCEL.taskType();
        service.on(new TaskCancelledByHand("t-1", type, List.of("p1", "p2")));
        verify(engine).removalFailed("p1", "Raúl canceló a mano el encargo de borrarla");
        verify(engine, org.mockito.Mockito.times(1)).removalFailed(anyString(), anyString());
    }

    @Test
    void cancellingAnythingElseByHandDoesNotConcernTheEngine() {
        service.on(new TaskCancelledByHand("t-1", AiRequestType.PUBLER_SCHEDULE.taskType(), List.of("p1")));
        service.on(new TaskCancelledByHand("t-2", null, List.of("p1")));
        service.on(new TaskCancelledByHand("t-3", AiRequestType.PUBLER_CANCEL.taskType(), List.of()));
        verifyNoInteractions(engine);
    }
}
