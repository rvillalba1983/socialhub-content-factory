package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.socialhub.platform.NotFoundException;
import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.promotion.PromotionQueries.QualityRules;
import com.socialhub.publishing.domain.Citation;
import com.socialhub.publishing.domain.CitationRepository;
import com.socialhub.publishing.domain.LinkState;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationFile;
import com.socialhub.publishing.domain.PublicationFileRepository;
import com.socialhub.publishing.domain.PublicationRepository;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.QualityAcceptance;
import com.socialhub.publishing.domain.QualityIssue;
import com.socialhub.publishing.domain.QualityIssue.Level;
import com.socialhub.publishing.domain.QualityRepository;
import com.socialhub.publishing.domain.ReviewIssue;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/**
 * Control de calidad: qué avisos bloquean, cuáles solo informan, qué se acepta y cuándo se rechaza. Sin Spring: los puertos
 * son mocks de Mockito y el archivo de la publicación es una imagen real en una carpeta temporal.
 */
class QualityServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T00:30:00Z");
    private static final String PUB = "pub-1";
    private static final String PROMO = "promo";

    @TempDir Path dir;

    private final PublicationRepository publications = mock(PublicationRepository.class);
    private final PublicationFileRepository files = mock(PublicationFileRepository.class);
    private final QualityRepository quality = mock(QualityRepository.class);
    private final CitationRepository citations = mock(CitationRepository.class);
    private final CitationChecks citationChecks = mock(CitationChecks.class);
    private final LinkChecks linkChecks = mock(LinkChecks.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final VideoInspections videos = mock(VideoInspections.class);
    private final Clock clock = Clock.fixed(NOW, ZoneId.of("Europe/Madrid"));
    private QualityService service;

    @BeforeEach
    void setUp() throws IOException {
        service = new QualityService(publications, files, quality, citations, citationChecks, linkChecks, promotions, events, clock, videos);
        when(promotions.qualityRulesOf(PROMO)).thenReturn(new QualityRules(List.of(), "", ""));
        when(promotions.brandOf(PROMO)).thenReturn("marca");
        when(promotions.promotionIdsOf("marca")).thenReturn(List.of(PROMO));
        Path photo = dir.resolve("foto.jpg");
        ImageIO.write(new BufferedImage(40, 50, BufferedImage.TYPE_INT_RGB), "jpg", photo.toFile());
        when(files.files(PUB)).thenReturn(List.of(new PublicationFile(photo.toString(), PublicationFile.Origin.MANUAL, NOW, null, null)));
    }

    private static Publication publication(String id, String promotionId, String caption) {
        return publication(id, promotionId, caption, PublicationStatus.IDEA, LocalDate.of(2026, 12, 10));
    }

    private static Publication publication(String id, String promotionId, String caption, PublicationStatus status, LocalDate on) {
        return Publication.builder().id(id).promotionId(promotionId).platform(Platform.INSTAGRAM).type("Post")
                .title("Título " + id).scheduledOn(on).scheduledTime(LocalTime.of(10, 0))
                .status(status).caption(caption).hashtags("").build();
    }

    /** La publicación y las demás del repositorio (que incluye a la propia, como en la base de datos). */
    private void publicationIs(Publication p, Publication... others) {
        List<Publication> all = new ArrayList<>(List.of(p));
        all.addAll(List.of(others));
        when(publications.findById(p.getId())).thenReturn(Optional.of(p));
        when(publications.findAll()).thenReturn(all);
    }

    @Test
    void aCleanPublicationHasNoIssuesAndNoCitationIsChecked() {
        publicationIs(publication(PUB, PROMO, "Texto de prueba"));

        assertThat(service.issues(PUB)).isEmpty();
        assertThat(service.openIssues(PUB)).isZero();
        verify(citationChecks, never()).check(anyString(), anyList());
    }

    @Test
    void blockingIssuesComeBeforeTheInformativeOnes() {
        when(promotions.qualityRulesOf(PROMO)).thenReturn(new QualityRules(List.of("compra ya"), "", ""));
        publicationIs(publication(PUB, PROMO, "¡Compra ya! https://ejemplo.es/libro"));

        assertThat(service.issues(PUB)).extracting(QualityIssue::key, QualityIssue::level)
                .containsExactly(tuple("FORBIDDEN:compra ya", Level.BLOCKING), tuple("LINK:https://ejemplo.es/libro", Level.INFO));
    }

    @Test
    void openIssuesCountsOnlyTheBlockingIssuesThatAreNotAccepted() {
        when(promotions.qualityRulesOf(PROMO)).thenReturn(new QualityRules(List.of("compra ya"), "", ""));
        publicationIs(publication(PUB, PROMO, "Compra ya https://ejemplo.es/a"));
        when(quality.reviewIssues(PUB)).thenReturn(List.of(new ReviewIssue("CLAUDE:tono", "El tono es agresivo.")));
        when(quality.acceptances(PUB)).thenReturn(Map.of("FORBIDDEN:compra ya", new QualityAcceptance("Es el título del libro", NOW)));

        assertThat(service.openIssues(PUB)).isEqualTo(1);
    }

    @Test
    void anAcceptedIssueKeepsItsReasonAndItsDate() {
        when(promotions.qualityRulesOf(PROMO)).thenReturn(new QualityRules(List.of("compra ya"), "", ""));
        publicationIs(publication(PUB, PROMO, "Compra ya"));
        when(quality.acceptances(PUB)).thenReturn(Map.of("FORBIDDEN:compra ya", new QualityAcceptance("Es el título del libro", NOW)));

        assertThat(service.issues(PUB)).singleElement().satisfies(i -> {
            assertThat(i.acceptedReason()).isEqualTo("Es el título del libro");
            assertThat(i.acceptedAt()).isEqualTo(NOW);
            assertThat(i.open()).isFalse();
        });
    }

    @Test
    void anAcceptedCitationOrReviewOfClaudeStopsBlockingToo() {
        Citation citation = new Citation("una frase inventada", "guia.pdf", "página 3");
        publicationIs(publication(PUB, PROMO, "Texto"));
        when(citations.citations(PUB)).thenReturn(List.of(citation));
        when(citationChecks.check(PROMO, List.of(citation)))
                .thenReturn(List.of(new CitationChecks.Result("CITATION:1", false, "Cita no encontrada")));
        when(quality.reviewIssues(PUB)).thenReturn(List.of(new ReviewIssue("CLAUDE:tono", "El tono es agresivo.")));
        when(quality.acceptances(PUB)).thenReturn(Map.of(
                "CITATION:1", new QualityAcceptance("Es la cita de otra edición", NOW),
                "CLAUDE:tono", new QualityAcceptance("El tono es intencionado", NOW)));

        assertThat(service.openIssues(PUB)).isZero();
        assertThat(service.issues(PUB)).extracting(QualityIssue::acceptedReason)
                .containsExactly("Es la cita de otra edición", "El tono es intencionado");
    }

    @Test
    void aCaptionAlreadyUsedInTheSamePromotionBlocks() {
        publicationIs(publication(PUB, PROMO, "Mismo texto"),
                publication("otra", PROMO, "  MISMO   texto  ", PublicationStatus.SCHEDULED, LocalDate.of(2026, 12, 11)),
                publication("cancelada", PROMO, "Mismo texto", PublicationStatus.CANCELLED, LocalDate.of(2026, 12, 12)),
                publication("ajena", "otra-promo", "Mismo texto", PublicationStatus.SCHEDULED, LocalDate.of(2026, 12, 13)));

        assertThat(service.issues(PUB)).extracting(QualityIssue::key, QualityIssue::level)
                .containsExactly(tuple("DUPLICATE:otra", Level.BLOCKING));
    }

    @Test
    void aCitationNotFoundInThePromotionBlocks() {
        Citation citation = new Citation("una frase inventada", "guia.pdf", "página 3");
        publicationIs(publication(PUB, PROMO, "Texto"));
        when(citations.citations(PUB)).thenReturn(List.of(citation));
        when(citationChecks.check(PROMO, List.of(citation)))
                .thenReturn(List.of(new CitationChecks.Result("CITATION:1", false, "Cita no encontrada")));

        assertThat(service.issues(PUB)).singleElement().satisfies(i -> {
            assertThat(i.key()).isEqualTo("CITATION:1");
            assertThat(i.source()).isEqualTo(QualityIssue.Source.CODE);
            assertThat(i.level()).isEqualTo(Level.BLOCKING);
        });
        assertThat(service.openIssues(PUB)).isEqualTo(1);
    }

    @Test
    void aVerifiedCitationOnlyInforms() {
        Citation citation = new Citation("una frase de la guía", "guia.pdf", null);
        publicationIs(publication(PUB, PROMO, "Texto"));
        when(citations.citations(PUB)).thenReturn(List.of(citation));
        when(citationChecks.check(PROMO, List.of(citation)))
                .thenReturn(List.of(new CitationChecks.Result("CITATION:2", true, "Cita verificada en «guia.pdf», página 3.")));

        assertThat(service.issues(PUB)).singleElement().satisfies(i -> {
            assertThat(i.key()).isEqualTo("CITATION:2");
            assertThat(i.level()).isEqualTo(Level.INFO);
        });
        assertThat(service.openIssues(PUB)).isZero();
    }

    @Test
    void theReviewOfClaudeIsABlockingIssueFromClaude() {
        publicationIs(publication(PUB, PROMO, "Texto"));
        when(quality.reviewIssues(PUB)).thenReturn(List.of(new ReviewIssue("CLAUDE:tono", "El tono es agresivo.")));

        assertThat(service.issues(PUB)).singleElement().satisfies(i -> {
            assertThat(i.source()).isEqualTo(QualityIssue.Source.CLAUDE);
            assertThat(i.level()).isEqualTo(Level.BLOCKING);
            assertThat(i.message()).isEqualTo("El tono es agresivo.");
        });
    }

    @Test
    void aLinkAlreadyCheckedShowsItsState() {
        publicationIs(publication(PUB, PROMO, "Mira https://a.es/x y https://b.es/y y https://c.es/z"));
        when(linkChecks.known("https://a.es/x")).thenReturn(Optional.of(LinkState.OK));
        when(linkChecks.known("https://b.es/y")).thenReturn(Optional.of(LinkState.NOT_RESPONDING));
        when(linkChecks.known("https://c.es/z")).thenReturn(Optional.of(LinkState.REFUSED));

        assertThat(service.issues(PUB)).extracting(QualityIssue::message).containsExactly(
                "Enlace OK: https://a.es/x",
                "No responde: https://b.es/y",
                "No comprobado: https://c.es/z (SocialHub no comprueba direcciones privadas ni locales).");
        verify(linkChecks, never()).request(anyString(), any());
    }

    @Test
    void anUncheckedHttpsLinkIsRequestedInTheBackgroundAndTheFichaIsRefreshedWhenItEnds() {
        publicationIs(publication(PUB, PROMO, "Mira https://d.es/z"));

        assertThat(service.issues(PUB)).singleElement().satisfies(i ->
                assertThat(i.message()).isEqualTo("No comprobado: https://d.es/z (comprobándolo; vuelve a mirar en unos segundos)."));
        ArgumentCaptor<Runnable> done = ArgumentCaptor.forClass(Runnable.class);
        verify(linkChecks).request(eq("https://d.es/z"), done.capture());
        verifyNoInteractions(events);

        done.getValue().run();

        verify(events).publishEvent(new FactoryChanged("publication", PUB));
    }

    @Test
    void aPlainHttpLinkIsNotRequestedAndSaysWhy() {
        publicationIs(publication(PUB, PROMO, "Mira http://e.es/x"));

        assertThat(service.issues(PUB)).extracting(QualityIssue::message)
                .containsExactly("No comprobado: http://e.es/x (solo se comprueban enlaces https).");
        verify(linkChecks, never()).known(anyString());
        verify(linkChecks, never()).request(anyString(), any());
    }

    @Test
    void onlyTheFirstFiveLinksAreCheckedAndTheSixthSaysSo() {
        publicationIs(publication(PUB, PROMO, "https://l1.es/a https://l2.es/a https://l3.es/a https://l4.es/a https://l5.es/a https://l6.es/a"));
        when(linkChecks.known(anyString())).thenReturn(Optional.of(LinkState.OK));

        assertThat(service.issues(PUB)).extracting(QualityIssue::message).containsExactly(
                "Enlace OK: https://l1.es/a", "Enlace OK: https://l2.es/a", "Enlace OK: https://l3.es/a",
                "Enlace OK: https://l4.es/a", "Enlace OK: https://l5.es/a",
                "No comprobado: https://l6.es/a (solo se comprueban los 5 primeros enlaces).");
        verify(linkChecks, times(5)).known(anyString());
    }

    @Test
    void aTextAlreadyUsedInAnotherPromotionOfTheSameBrandIsReported() {
        when(promotions.promotionIdsOf("marca")).thenReturn(List.of(PROMO, "otra"));
        publicationIs(publication(PUB, PROMO, "Compra el libro ya"),
                publication("antigua", "otra", "compra el libro YA", PublicationStatus.SCHEDULED, LocalDate.of(2026, 11, 3)));

        assertThat(service.issues(PUB)).singleElement().satisfies(i -> {
            assertThat(i.key()).isEqualTo("REUSED:antigua");
            assertThat(i.level()).isEqualTo(Level.INFO);
            assertThat(i.message()).isEqualTo("Este texto ya se usó el 3 nov 2026 (publicación antigua, «Título antigua»).");
        });
    }

    @Test
    void theReusedTextListsTheThreeEarliestUsesAndSkipsCancelledAndEmptyOnes() {
        when(promotions.promotionIdsOf("marca")).thenReturn(List.of(PROMO, "otra"));
        publicationIs(publication(PUB, PROMO, "Texto repetido"),
                publication("d", "otra", "Texto repetido", PublicationStatus.SCHEDULED, LocalDate.of(2026, 12, 20)),
                publication("a", "otra", "Texto repetido", PublicationStatus.SCHEDULED, LocalDate.of(2026, 11, 1)),
                publication("b", "otra", "Texto repetido", PublicationStatus.SCHEDULED, LocalDate.of(2026, 11, 15)),
                publication("c", "otra", "Texto repetido", PublicationStatus.SCHEDULED, LocalDate.of(2026, 12, 1)),
                publication("cancelada", "otra", "Texto repetido", PublicationStatus.CANCELLED, LocalDate.of(2026, 10, 1)),
                publication("vacia", "otra", null, PublicationStatus.SCHEDULED, LocalDate.of(2026, 10, 2)));

        assertThat(service.issues(PUB)).extracting(QualityIssue::key)
                .containsExactly("REUSED:a", "REUSED:b", "REUSED:c");
    }

    @Test
    void aPublicationWithoutCaptionAtAllOnlyReportsTheMissingText() {
        when(promotions.promotionIdsOf("marca")).thenReturn(List.of(PROMO, "otra"));
        publicationIs(publication(PUB, PROMO, null),
                publication("otra-nula", "otra", null, PublicationStatus.SCHEDULED, LocalDate.of(2026, 11, 1)));

        assertThat(service.issues(PUB)).extracting(QualityIssue::key).containsExactly("TEXT_MISSING");
    }

    @Test
    void aPublicationWithoutTextHasNoReusedTextToReport() {
        when(promotions.promotionIdsOf("marca")).thenReturn(List.of(PROMO, "otra"));
        publicationIs(publication(PUB, PROMO, "  "),
                publication("otra-vacia", "otra", "  ", PublicationStatus.SCHEDULED, LocalDate.of(2026, 11, 1)));

        assertThat(service.issues(PUB)).extracting(QualityIssue::key).containsExactly("TEXT_MISSING");
    }

    @Test
    void acceptingAnIssueKeepsTheTrimmedReasonAndPublishesTheChange() {
        when(promotions.qualityRulesOf(PROMO)).thenReturn(new QualityRules(List.of("compra ya"), "", ""));
        publicationIs(publication(PUB, PROMO, "Compra ya"));
        when(quality.acceptances(PUB)).thenReturn(Map.of(), Map.of("FORBIDDEN:compra ya", new QualityAcceptance("Es el título del libro", NOW)));

        List<QualityIssue> after = service.accept(PUB, "FORBIDDEN:compra ya", "  Es el título del libro  ");

        verify(quality).accept(PUB, "FORBIDDEN:compra ya", "Es el título del libro", NOW);
        verify(events).publishEvent(new FactoryChanged("publication", PUB));
        assertThat(after).singleElement().satisfies(i -> assertThat(i.open()).isFalse());
    }

    @Test
    void aReasonOfThreeCharactersIsEnoughButLessIsRefused() {
        when(promotions.qualityRulesOf(PROMO)).thenReturn(new QualityRules(List.of("compra ya"), "", ""));
        publicationIs(publication(PUB, PROMO, "Compra ya"));

        assertThatThrownBy(() -> service.accept(PUB, "FORBIDDEN:compra ya", null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Indica por qué aceptas el aviso");
        assertThatThrownBy(() -> service.accept(PUB, "FORBIDDEN:compra ya", "  ab "))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Indica por qué aceptas el aviso");
        verify(quality, never()).accept(anyString(), anyString(), anyString(), any());

        service.accept(PUB, "FORBIDDEN:compra ya", "  abc ");

        verify(quality).accept(PUB, "FORBIDDEN:compra ya", "abc", NOW);
    }

    @Test
    void anIssueThatIsNotBlockingNowCannotBeAccepted() {
        when(promotions.qualityRulesOf(PROMO)).thenReturn(new QualityRules(List.of("compra ya"), "", ""));
        // Hay un aviso bloqueante abierto (FORBIDDEN:compra ya) y un enlace que solo informa
        publicationIs(publication(PUB, PROMO, "Compra ya https://a.es/x"));

        assertThatThrownBy(() -> service.accept(PUB, "FORBIDDEN:otra", "motivo"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Ese aviso ya no está en la publicación");
        // Un aviso informativo (enlace) tampoco se acepta: nunca bloqueó
        assertThatThrownBy(() -> service.accept(PUB, "LINK:https://a.es/x", "motivo"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Ese aviso ya no está en la publicación");
        verify(quality, never()).accept(anyString(), anyString(), anyString(), any());
    }

    @Test
    void invalidatingAcceptancesClearsThemForThePublication() {
        service.invalidateAcceptances(PUB);

        verify(quality).clearAcceptances(PUB);
    }

    @Test
    void applyingAReviewStoresItsIssuesWithTheTaskAndPublishesTheChange() {
        publicationIs(publication(PUB, PROMO, "Texto"));
        List<ReviewIssue> review = List.of(new ReviewIssue("CLAUDE:tono", "El tono es agresivo."));

        service.applyReview(PUB, review, "task-9");

        verify(quality).replaceReviewIssues(PUB, review, "task-9", NOW);
        verify(events).publishEvent(new FactoryChanged("publication", PUB));
    }

    @Test
    void aMissingPublicationIsNotFound() {
        when(publications.findById("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.issues("nope"))
                .isInstanceOf(NotFoundException.class).hasMessage("No existe la publicación nope");
        assertThatThrownBy(() -> service.applyReview("nope", List.of(), "t"))
                .isInstanceOf(NotFoundException.class).hasMessage("No existe la publicación nope");
        verifyNoInteractions(quality, events);
    }
}
