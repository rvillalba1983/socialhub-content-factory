package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiOrders;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.platform.AppModeHolder;
import com.socialhub.publishing.domain.AutoRequestRepository;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationFileRepository;
import com.socialhub.publishing.domain.PublicationRepository;
import com.socialhub.publishing.domain.PublicationStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Los encargos que SocialHub pide sola a Claude (textos y revisión de calidad) sin Spring: qué publicaciones entran, los
 * lotes de diez, lo que se recuerda para no repetirlo y lo que cuenta. Los repositorios y el motor de encargos se simulan
 * con Mockito; la transacción es una {@link TransactionTemplate} sobre un gestor simulado.
 */
class AutoRequestsUnitTest {

    static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    static final String CAPTIONS = AutoRequests.CAPTIONS;
    static final String REVIEW = AutoRequests.REVIEW;

    PublicationRepository publications = mock(PublicationRepository.class);
    AutoRequestRepository done = mock(AutoRequestRepository.class);
    PublicationFileRepository files = mock(PublicationFileRepository.class);
    AiOrders orders = mock(AiOrders.class);
    TransactionTemplate transactions = new TransactionTemplate(mock(PlatformTransactionManager.class));
    Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    AutoRequests requests;

    /** Todas las publicaciones de la prueba, en el orden en que las devuelve el repositorio. */
    List<Publication> all = new ArrayList<>();
    /** Publicaciones que ya tienen sus piezas. */
    Set<String> withPieces = new HashSet<>();
    /** Ids que el servicio pidió mirar en el repositorio de piezas. */
    List<String> asked = new ArrayList<>();

    @BeforeEach
    void setUp() {
        // runIn no hace nada si otra prueba de la misma JVM dejó SocialHub parado (variable estática)
        AppModeHolder.resume();
        when(publications.findAll()).thenReturn(all);
        when(files.withFiles(anyCollection())).thenAnswer(inv -> {
            Collection<String> ids = inv.getArgument(0);
            asked.addAll(ids);
            return ids.stream().filter(withPieces::contains).collect(Collectors.toSet());
        });
        when(orders.submitInternal(anyString(), any(), anyString(), anyString(), anyList())).thenReturn("task-1");
        requests = new AutoRequests(publications, done, files, orders, transactions, clock);
    }

    // ------------------------------------------------------------------ Ayudas

    private Publication build(String id, String promotion, String type, PublicationStatus status, String caption,
                              String hashtags, boolean demo) {
        return Publication.builder().id(id).promotionId(promotion).platform(Platform.INSTAGRAM).type(type)
                .title("Título " + id).scheduledOn(LocalDate.of(2026, 12, 20)).scheduledTime(LocalTime.NOON)
                .status(status).caption(caption).hashtags(hashtags).demo(demo).build();
    }

    /** Añade una publicación con sus piezas a la prueba. */
    private Publication make(String id, String promotion, String type, PublicationStatus status, String caption) {
        Publication p = build(id, promotion, type, status, caption, null, false);
        all.add(p);
        withPieces.add(id);
        return p;
    }

    private static List<String> ids(String prefix, int from, int to) {
        List<String> out = new ArrayList<>();
        for (int i = from; i <= to; i++) out.add(prefix + i);
        return out;
    }

    private void verifyNoTextOrders() {
        verify(orders, never()).submitInternal(anyString(), eq(AiRequestType.CAPTIONS), anyString(), anyString(), anyList());
    }

    private void verifyNoReviewOrders() {
        verify(orders, never()).submitInternal(anyString(), eq(AiRequestType.QUALITY_REVIEW), anyString(), anyString(), anyList());
    }

    // ------------------------------------------------------------------ Huella del texto

    @Test
    void theFingerprintIsSixteenBytesInHex() {
        String fp = AutoRequests.fingerprint(build("p1", "promo-a", "Post", PublicationStatus.IN_REVIEW, "Texto", "#a", false));

        assertThat(fp).matches("[0-9a-f]{32}");
    }

    @Test
    void theFingerprintFollowsTitleCaptionAndHashtags() {
        String base = AutoRequests.fingerprint(build("p1", "promo-a", "Post", PublicationStatus.IN_REVIEW, "Texto", "#a", false));

        assertThat(AutoRequests.fingerprint(build("p1", "promo-a", "Post", PublicationStatus.IN_REVIEW, "Texto", "#a", false)))
                .isEqualTo(base);
        assertThat(AutoRequests.fingerprint(build("p1", "promo-a", "Post", PublicationStatus.IN_REVIEW, "Otro", "#a", false)))
                .isNotEqualTo(base);
        assertThat(AutoRequests.fingerprint(build("p1", "promo-a", "Post", PublicationStatus.IN_REVIEW, "Texto", "#b", false)))
                .isNotEqualTo(base);
        assertThat(AutoRequests.fingerprint(build("p9", "promo-a", "Post", PublicationStatus.IN_REVIEW, "Texto", "#a", false)))
                .isNotEqualTo(base);
    }

    @Test
    void aMissingCaptionOrHashtagsCountsAsEmpty() {
        String empty = AutoRequests.fingerprint(build("p1", "promo-a", "Post", PublicationStatus.IN_REVIEW, "", "", false));

        assertThat(AutoRequests.fingerprint(build("p1", "promo-a", "Post", PublicationStatus.IN_REVIEW, null, null, false)))
                .isEqualTo(empty);
    }

    // ------------------------------------------------------------------ Textos: quién entra

    @Test
    void textsAreAskedPerPromotionAndCounted() {
        make("p1", "promo-a", "Post", PublicationStatus.IN_PRODUCTION, null);
        make("p2", "promo-a", "Carrusel", PublicationStatus.IN_PRODUCTION, null);
        make("p3", "promo-b", "Reel", PublicationStatus.DRAFT, null);

        int n = requests.requestDue();

        assertThat(n).isEqualTo(2);
        verify(orders).submitInternal(eq("promo-a"), eq(AiRequestType.CAPTIONS),
                eq("Textos de 2 publicaciones en producción"), anyString(), eq(List.of("p1", "p2")));
        verify(orders).submitInternal(eq("promo-b"), eq(AiRequestType.CAPTIONS),
                eq("Textos de 1 publicación en producción"), anyString(), eq(List.of("p3")));
        verify(done).add("p1", CAPTIONS, "", "task-1", NOW);
        verify(done).add("p2", CAPTIONS, "", "task-1", NOW);
        verify(done).add("p3", CAPTIONS, "", "task-1", NOW);
    }

    @Test
    void theRepositoryOfPiecesIsAskedOnlyAboutPublicationsThatMayGetText() {
        make("p1", "promo-a", "Post", PublicationStatus.IN_PRODUCTION, null);
        make("p2", "promo-a", "Post", PublicationStatus.IN_PRODUCTION, null);
        all.set(1, build("p2", "promo-a", "Post", PublicationStatus.IN_PRODUCTION, null, null, true));
        make("p3", "promo-a", "Post", PublicationStatus.DRAFT, null);
        make("p4", "promo-a", "Post", PublicationStatus.IN_REVIEW, null);
        make("p5", "promo-a", "Post", PublicationStatus.IN_PRODUCTION, "Texto");

        requests.requestDue();

        assertThat(asked).containsExactly("p1", "p3");
    }

    @Test
    void aDemoPublicationGetsNoTexts() {
        all.add(build("p1", "promo-a", "Post", PublicationStatus.IN_PRODUCTION, null, null, true));
        withPieces.add("p1");

        assertThat(requests.requestDue()).isZero();
        verifyNoTextOrders();
    }

    @Test
    void aStoryGetsNoTextsBecauseItGetsNoCaption() {
        make("p1", "promo-a", "Historia", PublicationStatus.IN_PRODUCTION, null);

        assertThat(requests.requestDue()).isZero();
        verifyNoTextOrders();
    }

    @Test
    void aPublicationWithTextIsLeftAlone() {
        make("p1", "promo-a", "Post", PublicationStatus.IN_PRODUCTION, "Texto que ya tiene");

        assertThat(requests.requestDue()).isZero();
        verifyNoTextOrders();
    }

    @Test
    void aPublicationWaitsForItsPiecesBeforeItsTexts() {
        make("p1", "promo-a", "Post", PublicationStatus.IN_PRODUCTION, null);
        withPieces.remove("p1");

        assertThat(requests.requestDue()).isZero();
        verifyNoTextOrders();
    }

    @Test
    void aPublicationAlreadyAskedForIsNotAskedAgain() {
        make("p1", "promo-a", "Post", PublicationStatus.IN_PRODUCTION, null);
        when(done.exists("p1", CAPTIONS, "")).thenReturn(true);

        assertThat(requests.requestDue()).isZero();
        verifyNoTextOrders();
    }

    // ------------------------------------------------------------------ Textos: lotes y fallos

    @Test
    void aBatchHoldsAtMostTenPublications() {
        for (int i = 1; i <= 11; i++) make("p" + i, "promo-a", "Post", PublicationStatus.IN_PRODUCTION, null);

        int n = requests.requestDue();

        assertThat(n).isEqualTo(2);
        verify(orders).submitInternal(eq("promo-a"), eq(AiRequestType.CAPTIONS),
                eq("Textos de 10 publicaciones en producción"), anyString(), eq(ids("p", 1, 10)));
        verify(orders).submitInternal(eq("promo-a"), eq(AiRequestType.CAPTIONS),
                eq("Textos de 1 publicación en producción"), anyString(), eq(List.of("p11")));
    }

    @Test
    void exactlyTenPublicationsAreOneOrder() {
        for (int i = 1; i <= 10; i++) make("p" + i, "promo-a", "Post", PublicationStatus.IN_PRODUCTION, null);

        assertThat(requests.requestDue()).isEqualTo(1);
        verify(orders, times(1)).submitInternal(anyString(), eq(AiRequestType.CAPTIONS), anyString(), anyString(), anyList());
    }

    @Test
    void aFailedOrderIsNotCountedAndNotRemembered() {
        make("p1", "promo-a", "Post", PublicationStatus.IN_PRODUCTION, null);
        when(orders.submitInternal(anyString(), any(), anyString(), anyString(), anyList()))
                .thenThrow(new RuntimeException("sin cuota"));

        assertThat(requests.requestDue()).isZero();
        verify(done, never()).add(anyString(), anyString(), anyString(), anyString(), any());
    }

    // ------------------------------------------------------------------ Revisión de calidad

    @Test
    void aReviewIsAskedForPublicationsInReviewWithTextOrStory() {
        Publication withText = make("p1", "promo-a", "Post", PublicationStatus.IN_REVIEW, "Texto");
        Publication story = make("p2", "promo-a", "Historia", PublicationStatus.IN_REVIEW, null);

        int n = requests.requestDue();

        assertThat(n).isEqualTo(2);
        verify(orders).submitInternal(eq("promo-a"), eq(AiRequestType.QUALITY_REVIEW),
                eq("Revisión · Título p1"), anyString(), eq(List.of("p1")));
        verify(orders).submitInternal(eq("promo-a"), eq(AiRequestType.QUALITY_REVIEW),
                eq("Revisión · Título p2"), anyString(), eq(List.of("p2")));
        verify(done).add("p1", REVIEW, AutoRequests.fingerprint(withText), "task-1", NOW);
        verify(done).add("p2", REVIEW, AutoRequests.fingerprint(story), "task-1", NOW);
    }

    @Test
    void aPublicationInReviewWithoutTextIsNotReviewed() {
        make("p1", "promo-a", "Post", PublicationStatus.IN_REVIEW, null);

        assertThat(requests.requestDue()).isZero();
        verifyNoReviewOrders();
    }

    @Test
    void aPublicationWithTextThatIsNotInReviewIsNotReviewed() {
        make("p1", "promo-a", "Post", PublicationStatus.DRAFT, "Texto");

        assertThat(requests.requestDue()).isZero();
        verifyNoReviewOrders();
    }

    @Test
    void aDemoPublicationInReviewIsNotReviewed() {
        all.add(build("p1", "promo-a", "Post", PublicationStatus.IN_REVIEW, "Texto", null, true));
        withPieces.add("p1");

        assertThat(requests.requestDue()).isZero();
        verifyNoReviewOrders();
    }

    @Test
    void aReviewedTextIsNotReviewedAgain() {
        Publication p = make("p1", "promo-a", "Post", PublicationStatus.IN_REVIEW, "Texto");
        when(done.exists("p1", REVIEW, AutoRequests.fingerprint(p))).thenReturn(true);

        assertThat(requests.requestDue()).isZero();
        verifyNoReviewOrders();
    }

    @Test
    void aChangedTextIsReviewedAgain() {
        Publication p = make("p1", "promo-a", "Post", PublicationStatus.IN_REVIEW, "Texto nuevo");
        when(done.exists("p1", REVIEW, "versión-vieja")).thenReturn(true);

        assertThat(requests.requestDue()).isEqualTo(1);
        verify(done).add("p1", REVIEW, AutoRequests.fingerprint(p), "task-1", NOW);
    }

    @Test
    void aFailedReviewOrderIsNotCountedAndNotRemembered() {
        make("p1", "promo-a", "Post", PublicationStatus.IN_REVIEW, "Texto");
        when(orders.submitInternal(anyString(), eq(AiRequestType.QUALITY_REVIEW), anyString(), anyString(), anyList()))
                .thenThrow(new RuntimeException("sin cuota"));

        assertThat(requests.requestDue()).isZero();
        verify(done, never()).add(anyString(), eq(REVIEW), anyString(), anyString(), any());
    }

    @Test
    void theCountIncludesTextsAndReviews() {
        make("p1", "promo-a", "Post", PublicationStatus.IN_PRODUCTION, null);
        make("p2", "promo-a", "Post", PublicationStatus.IN_REVIEW, "Texto");

        assertThat(requests.requestDue()).isEqualTo(2);
    }

    @Test
    void requestDueReturnsZeroWhenNothingIsDue() {
        assertThat(requests.requestDue()).isZero();
        verify(orders, never()).submitInternal(anyString(), any(), anyString(), anyString(), anyList());
    }

    // ------------------------------------------------------------------ Arranque

    @Test
    void runAsksForTheDueOrders() {
        make("p1", "promo-a", "Post", PublicationStatus.IN_PRODUCTION, null);

        requests.run();

        verify(orders).submitInternal(eq("promo-a"), eq(AiRequestType.CAPTIONS), anyString(), anyString(), anyList());
    }

    @Test
    void aFailureInsideRunIsLoggedAndDoesNotStopTheScheduler() {
        when(publications.findAll()).thenThrow(new IllegalStateException("base de datos caída"));

        assertThatCode(() -> requests.run()).doesNotThrowAnyException();
        verify(publications).findAll();
    }
}
