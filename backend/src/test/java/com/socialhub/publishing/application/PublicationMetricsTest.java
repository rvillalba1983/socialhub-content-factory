package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiOrders;
import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.publishing.domain.InstagramException;
import com.socialhub.publishing.domain.InstagramGateway;
import com.socialhub.publishing.domain.InstagramMediaInsights;
import com.socialhub.publishing.domain.MetricsEntry;
import com.socialhub.publishing.domain.MetricsRepository;
import com.socialhub.publishing.domain.MetricsStatus;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationRepository;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.PublishJob;
import com.socialhub.publishing.domain.PublishJobRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Métricas de publicaciones sin Spring: lo que {@link PublicationMetrics} decide al pedirlas, al leer la API de Meta, al
 * validar el encargo «Leer métricas», al aplicar la respuesta de Claude y al dar lo medido al balance. Los puertos son
 * réplicas en memoria; el reloj es fijo y la transacción es la de {@link TransactionTemplate} sobre un gestor simulado.
 */
class PublicationMetricsTest {

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    static final Instant WEEK_AGO = NOW.minus(Duration.ofDays(7));
    static final String KEY = "EAAB.clave-de-prueba";
    static final String OFFICIAL = "API oficial";

    final List<Publication> all = new ArrayList<>();
    final Map<String, MetricsEntry> store = new LinkedHashMap<>();
    final Map<String, PublishJob> jobsById = new LinkedHashMap<>();

    PublicationRepository publications = mock(PublicationRepository.class);
    MetricsRepository metrics = mock(MetricsRepository.class);
    PublishJobRepository jobs = mock(PublishJobRepository.class);
    AiOrders orders = mock(AiOrders.class);
    InstagramGateway instagram = mock(InstagramGateway.class);
    InstagramCredentials credentials = mock(InstagramCredentials.class);
    ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    PublicationMetrics service;

    @BeforeEach
    void setUp() {
        when(publications.findAll()).thenAnswer(i -> List.copyOf(all));
        when(publications.findById(anyString())).thenAnswer(i -> all.stream()
                .filter(p -> p.getId().equals(i.<String>getArgument(0))).findFirst());
        when(metrics.all()).thenAnswer(i -> List.copyOf(store.values()));
        when(metrics.find(anyString())).thenAnswer(i -> Optional.ofNullable(store.get(i.<String>getArgument(0))));
        doAnswer(i -> {
            MetricsEntry e = i.getArgument(0);
            store.put(e.publicationId(), e);
            return null;
        }).when(metrics).save(any());
        when(jobs.find(anyString())).thenAnswer(i -> Optional.ofNullable(jobsById.get(i.<String>getArgument(0))));
        when(orders.submitInternal(anyString(), eq(AiRequestType.METRICS_READ), anyString(), anyString(), anyList()))
                .thenReturn("task-1");
        when(credentials.activeToken()).thenReturn(Optional.of(KEY));
        service = new PublicationMetrics(publications, metrics, jobs, orders,
                new TransactionTemplate(mock(PlatformTransactionManager.class)), events,
                Clock.fixed(NOW, ZoneOffset.UTC), instagram, credentials);
    }

    // ------------------------------------------------------------------ Datos de prueba

    private void add(String id, String promotion, Platform platform, PublicationStatus status, Instant publishedAt, boolean demo) {
        all.add(Publication.builder().id(id).promotionId(promotion).platform(platform).type("Reel").title("Título")
                .scheduledOn(LocalDate.of(2026, 11, 1)).scheduledTime(LocalTime.NOON).status(status)
                .confirmation(status == PublicationStatus.PUBLISHED ? "ok" : null)
                .publishedAt(publishedAt).demo(demo).build());
    }

    /** Publicada hace siete días en Instagram, en la promoción «promo»: ya es medible. */
    private void published(String id) {
        add(id, "promo", Platform.INSTAGRAM, PublicationStatus.PUBLISHED, WEEK_AGO, false);
    }

    private void job(String id, String route, String mediaId) {
        jobsById.put(id, new PublishJob(id, PublishJob.Status.PUBLISHED, 0, route, null, List.of(), mediaId,
                "https://www.instagram.com/reel/" + id + "/", null, 0, null, null, null, null, List.of(),
                WEEK_AGO, WEEK_AGO, 0));
    }

    private void stored(String id, MetricsStatus status, String task, int attempts, Instant requestedAt, String note) {
        store.put(id, new MetricsEntry(id, status, task, attempts, requestedAt, null, null, null, null, null, null, null, note));
    }

    private static AiJob metricsJob(String taskId, String... ids) {
        return new AiJob(taskId, AiRequestType.METRICS_READ, "promo", "marca", "Leer métricas", "goal", List.of(ids), NOW, null, false);
    }

    private static JsonNode json(String text) {
        return JSON.readTree(text);
    }

    // ------------------------------------------------------------------ of y run

    @Test
    void ofReturnsTheEntryStoredForThatPublicationOnly() {
        stored("p1", MetricsStatus.REQUESTED, "task-1", 1, WEEK_AGO, null);

        assertThat(service.of("p1")).hasValueSatisfying(m -> assertThat(m.status()).isEqualTo(MetricsStatus.REQUESTED));
        assertThat(service.of("otra")).isEmpty();
    }

    @Test
    void runAsksForTheDueMetrics() {
        service.run();

        verify(publications).findAll();
    }

    @Test
    void aFailureWhileRequestingIsLoggedAndDoesNotEscapeRun() {
        when(publications.findAll()).thenThrow(new IllegalStateException("base caída"));

        service.run();

        verify(orders, never()).submitInternal(anyString(), any(), anyString(), anyString(), anyList());
    }

    // ------------------------------------------------------------------ requestDue: cuál se pide

    @Test
    void aPublicationAlreadyMeasuredIsNotAskedAgain() {
        published("p1");
        store.put("p1", new MetricsEntry("p1", MetricsStatus.DONE, null, 1, WEEK_AGO, NOW, 5L, null, null, null, null, null, null));

        assertThat(service.requestDue()).isZero();
        verify(orders, never()).submitInternal(anyString(), any(), anyString(), anyString(), anyList());
    }

    @Test
    void aPublicationIsDueFromExactlySevenDaysAfterItWasPublished() {
        add("exacta", "promo", Platform.INSTAGRAM, PublicationStatus.PUBLISHED, NOW.minus(Duration.ofDays(7)), false);
        add("un-segundo-menos", "promo", Platform.INSTAGRAM, PublicationStatus.PUBLISHED,
                NOW.minus(Duration.ofDays(7)).plusSeconds(1), false);

        assertThat(service.requestDue()).isEqualTo(1);

        ArgumentCaptor<List<String>> inputs = ArgumentCaptor.forClass(List.class);
        verify(orders).submitInternal(eq("promo"), eq(AiRequestType.METRICS_READ), anyString(), anyString(), inputs.capture());
        assertThat(inputs.getValue()).containsExactly("exacta");
    }

    @Test
    void onlyPublishedNonDemoPublicationsAreAsked() {
        // Con fecha de publicación: solo el estado la descarta, no la falta de fecha
        add("programada", "promo", Platform.INSTAGRAM, PublicationStatus.SCHEDULED, WEEK_AGO, false);
        add("demo", "promo", Platform.INSTAGRAM, PublicationStatus.PUBLISHED, WEEK_AGO, true);

        assertThat(service.requestDue()).isZero();
    }

    @Test
    void aFailedRequestIsRetriedOnceTheRetryDelayHasPassedAndCountsTheAttempt() {
        published("p1");
        stored("p1", MetricsStatus.FAILED, "task-0", 1, NOW.minus(Duration.ofDays(2)), "motivo anterior");

        assertThat(service.requestDue()).isEqualTo(1);

        MetricsEntry m = store.get("p1");
        assertThat(m.status()).isEqualTo(MetricsStatus.REQUESTED);
        assertThat(m.attempts()).as("el segundo intento").isEqualTo(2);
        assertThat(m.requestedAt()).isEqualTo(NOW);
        assertThat(m.taskId()).isEqualTo("task-1");
    }

    @Test
    void aFailedRequestWithoutAttemptsLeftIsNotRetried() {
        published("p1");
        stored("p1", MetricsStatus.FAILED, "task-0", 3, NOW.minus(Duration.ofDays(2)), "motivo");

        assertThat(service.requestDue()).isZero();
        assertThat(store.get("p1").status()).isEqualTo(MetricsStatus.FAILED);
    }

    @Test
    void aFailedRequestIsNotRetriedBeforeTheRetryDelay() {
        published("p1");
        stored("p1", MetricsStatus.FAILED, "task-0", 1, NOW.minus(Duration.ofHours(12)), "motivo");

        assertThat(service.requestDue()).isZero();
    }

    @Test
    void theRetryDelayCountsExactlyOneDay() {
        published("p1");
        stored("p1", MetricsStatus.FAILED, "task-0", 1, NOW.minus(Duration.ofDays(1)), "motivo");

        assertThat(service.requestDue()).isEqualTo(1);
    }

    @Test
    void aRequestStillInFlightIsNotAskedAgain() {
        published("p1");
        stored("p1", MetricsStatus.REQUESTED, "task-0", 1, NOW.minus(Duration.ofDays(2)), null);

        assertThat(service.requestDue()).isZero();
    }

    // ------------------------------------------------------------------ requestDue: el encargo

    @Test
    void theOrderTitleSaysHowManyPublicationsItAsksFor() {
        published("p1");
        published("p2");

        assertThat(service.requestDue()).isEqualTo(1);

        verify(orders).submitInternal(eq("promo"), eq(AiRequestType.METRICS_READ),
                eq("Leer métricas de 2 publicaciones"), anyString(), anyList());
    }

    @Test
    void aSinglePublicationGetsTheSingularTitleAndANewAttemptOfOne() {
        published("p1");

        service.requestDue();

        verify(orders).submitInternal(eq("promo"), eq(AiRequestType.METRICS_READ),
                eq("Leer métricas de 1 publicación"), anyString(), anyList());
        assertThat(store.get("p1").attempts()).isEqualTo(1);
    }

    @Test
    void theRequestsOfOnePromotionAreSplitInBatchesOfTen() {
        for (int i = 1; i <= 11; i++) published("p" + i);

        assertThat(service.requestDue()).isEqualTo(2);

        ArgumentCaptor<List<String>> inputs = ArgumentCaptor.forClass(List.class);
        verify(orders, times(2)).submitInternal(eq("promo"), eq(AiRequestType.METRICS_READ), anyString(), anyString(), inputs.capture());
        assertThat(inputs.getAllValues().get(0)).hasSize(10);
        assertThat(inputs.getAllValues().get(1)).hasSize(1);
    }

    @Test
    void aPromotionWhoseRequestFailsDoesNotStopTheOthers() {
        add("a1", "promo-a", Platform.INSTAGRAM, PublicationStatus.PUBLISHED, WEEK_AGO, false);
        add("b1", "promo-b", Platform.INSTAGRAM, PublicationStatus.PUBLISHED, WEEK_AGO, false);
        when(orders.submitInternal(eq("promo-a"), any(), anyString(), anyString(), anyList()))
                .thenThrow(new IllegalStateException("cola llena"));
        when(orders.submitInternal(eq("promo-b"), any(), anyString(), anyString(), anyList())).thenReturn("task-b");

        assertThat(service.requestDue()).as("solo cuenta el encargo que sí se creó").isEqualTo(1);
        assertThat(store).doesNotContainKey("a1");
        assertThat(store.get("b1").taskId()).isEqualTo("task-b");
    }

    // ------------------------------------------------------------------ readByApi

    @Test
    void aSecondTryThatWorksKeepsTheFirstRequestDateAndCountsTheAttempt() {
        published("p1");
        job("p1", OFFICIAL, "m-1");
        stored("p1", MetricsStatus.FAILED, "task-0", 1, NOW.minus(Duration.ofDays(2)), "motivo");
        when(instagram.mediaInsights(KEY, "m-1")).thenReturn(new InstagramMediaInsights(1200L, 800L, 64L, null, 9L, 3L));

        assertThat(service.requestDue()).isZero();

        MetricsEntry m = store.get("p1");
        assertThat(m.status()).isEqualTo(MetricsStatus.DONE);
        assertThat(m.attempts()).isEqualTo(2);
        assertThat(m.requestedAt()).isEqualTo(NOW.minus(Duration.ofDays(2)));
        assertThat(m.measuredAt()).isEqualTo(NOW);
        verify(events).publishEvent(new FactoryChanged("publication", "p1"));
    }

    @Test
    void aReasonThatEndsWithAPeriodIsSavedWithoutIt() {
        published("p1");
        job("p1", OFFICIAL, "m-1");
        when(instagram.mediaInsights(KEY, "m-1")).thenThrow(new InstagramException(InstagramException.Kind.REJECTED,
                "la clave no tiene permiso para ver estadísticas."));

        assertThat(service.requestDue()).isEqualTo(1);

        assertThat(store.get("p1").note()).isEqualTo("La API de Meta no pudo: la clave no tiene permiso para ver estadísticas. "
                + "Se pide a Claude con Chrome.");
    }

    @Test
    void aFailureWithoutMessageIsSavedAsAnUnknownError() {
        published("p1");
        job("p1", OFFICIAL, "m-1");
        when(instagram.mediaInsights(KEY, "m-1")).thenThrow(new IllegalStateException());

        assertThat(service.requestDue()).isEqualTo(1);

        assertThat(store.get("p1").note()).isEqualTo("La API de Meta no pudo: error desconocido. Se pide a Claude con Chrome.");
    }

    @Test
    void aLongApiReasonIsCutTo500CharactersInTheNoteKeepingItsPrefix() {
        published("p1");
        job("p1", OFFICIAL, "m-1");
        when(instagram.mediaInsights(KEY, "m-1")).thenThrow(new InstagramException(InstagramException.Kind.REJECTED, "x".repeat(600)));

        assertThat(service.requestDue()).isEqualTo(1);

        String note = store.get("p1").note();
        assertThat(note).hasSize(500);
        assertThat(note).startsWith(PublicationMetrics.API_FAILED + "xxx");
    }

    // ------------------------------------------------------------------ validateOrder

    @Test
    void anOrderNeedsPublicationsOfItsOwnPromotion() {
        add("p1", "promo", Platform.INSTAGRAM, PublicationStatus.PUBLISHED, WEEK_AGO, false);
        add("ajena", "otra", Platform.INSTAGRAM, PublicationStatus.PUBLISHED, WEEK_AGO, false);

        assertThatThrownBy(() -> service.validateOrder("promo", List.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("El encargo lleva las publicaciones");
        assertThatThrownBy(() -> service.validateOrder("promo", List.of("ajena")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("La publicación «ajena» no existe en esta promoción");
        assertThatThrownBy(() -> service.validateOrder("promo", List.of("fantasma")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("La publicación «fantasma» no existe en esta promoción");
        assertThatCode(() -> service.validateOrder("promo", List.of("p1"))).doesNotThrowAnyException();
    }

    // ------------------------------------------------------------------ inputs

    @Test
    @SuppressWarnings("unchecked")
    void theInputsCarryTheDataOfEachPublicationWithItsDateAndLinkWhenThereIs() {
        add("p1", "promo", Platform.INSTAGRAM, PublicationStatus.PUBLISHED, WEEK_AGO, false);
        job("p1", OFFICIAL, "m-1");
        add("p2", "promo", Platform.INSTAGRAM, PublicationStatus.SCHEDULED, null, false);

        Map<String, Object> inputs = service.inputs(metricsJob("task-1", "p1", "p2"));

        List<Map<String, Object>> list = (List<Map<String, Object>>) inputs.get("publications");
        assertThat(list).hasSize(2);
        assertThat(list.get(0))
                .containsEntry("published_at", WEEK_AGO.toString())
                .containsEntry("url", "https://www.instagram.com/reel/p1/")
                .containsAllEntriesOf(PublishingQueriesService.forAi(all.get(0)));
        assertThat(list.get(1)).doesNotContainKeys("published_at", "url");
        assertThat(inputs).containsKeys("how", "expected_outputs");
        assertThat((String) inputs.get("expected_outputs")).contains("metrics:");
    }

    // ------------------------------------------------------------------ apply

    @Test
    void theAnswerMustCarryTheMetricsArray() {
        assertThatThrownBy(() -> service.apply(metricsJob("task-1", "p1"), json("{}"), json("{}")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Falta «outputs.metrics»");
    }

    @Test
    void metricsOfAPublicationThatWasNotAskedAreRefusedAndNothingIsSaved() {
        assertThatThrownBy(() -> service.apply(metricsJob("task-1", "p1"),
                json("{\"metrics\":[{\"publication_id\":\"p2\"}]}"), json("{}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Métricas de una publicación que no se pidió: «p2»");
        verify(metrics, never()).save(any());
    }

    @Test
    void aRepeatedPublicationIsRefused() {
        assertThatThrownBy(() -> service.apply(metricsJob("task-1", "p1"),
                json("{\"metrics\":[{\"publication_id\":\"p1\"},{\"publication_id\":\"p1\"}]}"), json("{}")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Métricas repetidas de «p1»");
    }

    @Test
    void theMetricsOfEveryPublicationAreSavedWithTheirNoteAndAnEventEach() {
        String answer = """
                {"metrics":[
                  {"publication_id":"p1","views":10,"reach":5,"likes":2,"comments":null,"saves":0,"shares":1,"note":"Visto en el perfil"},
                  {"publication_id":"p2","views":null,"note":null}],
                 "summary":"dos publicaciones"}""";

        String result = service.apply(metricsJob("task-1", "p1", "p2"), json(answer), json("{}"));

        assertThat(result).isEqualTo("Métricas guardadas de 2 publicaciones · dos publicaciones");
        MetricsEntry p1 = store.get("p1");
        assertThat(p1.status()).isEqualTo(MetricsStatus.DONE);
        assertThat(p1.taskId()).isEqualTo("task-1");
        assertThat(p1.attempts()).isEqualTo(1);
        assertThat(p1.requestedAt()).isEqualTo(NOW);
        assertThat(p1.measuredAt()).isEqualTo(NOW);
        assertThat(p1.views()).isEqualTo(10L);
        assertThat(p1.reach()).isEqualTo(5L);
        assertThat(p1.likes()).isEqualTo(2L);
        assertThat(p1.comments()).as("sin dato").isNull();
        assertThat(p1.saves()).isEqualTo(0L);
        assertThat(p1.shares()).isEqualTo(1L);
        assertThat(p1.note()).isEqualTo("Visto en el perfil");
        MetricsEntry p2 = store.get("p2");
        assertThat(p2.views()).isNull();
        assertThat(p2.note()).isNull();
        verify(events).publishEvent(new FactoryChanged("publication", "p1"));
        verify(events).publishEvent(new FactoryChanged("publication", "p2"));
    }

    @Test
    void aSingleMeasureWithoutSummaryHasNoTrailingSeparator() {
        String result = service.apply(metricsJob("task-1", "p1"),
                json("{\"metrics\":[{\"publication_id\":\"p1\",\"views\":3}],\"summary\":\"  \"}"), json("{}"));

        assertThat(result).isEqualTo("Métricas guardadas de 1 publicación");
    }

    @Test
    void theApiNoteOfAFailedTryStaysNextToClaudesNoteAndTheAttemptsCount() {
        stored("p1", MetricsStatus.REQUESTED, "task-1", 2, NOW.minus(Duration.ofDays(2)),
                "La API de Meta no pudo: sin permiso. Se pide a Claude con Chrome.");

        service.apply(metricsJob("task-1", "p1"), json("{\"metrics\":[{\"publication_id\":\"p1\",\"note\":\"Visto\"}]}"), json("{}"));

        MetricsEntry m = store.get("p1");
        assertThat(m.note()).isEqualTo("La API de Meta no pudo: sin permiso. Se pide a Claude con Chrome. · Visto");
        assertThat(m.attempts()).isEqualTo(2);
        assertThat(m.requestedAt()).isEqualTo(NOW.minus(Duration.ofDays(2)));
    }

    @Test
    void theApiNoteStandsAloneWhenClaudeLeavesNoNoteOrAnEmptyOne() {
        String apiNote = "La API de Meta no pudo: sin permiso. Se pide a Claude con Chrome.";
        stored("p1", MetricsStatus.REQUESTED, "task-1", 1, NOW.minus(Duration.ofDays(2)), apiNote);
        stored("p2", MetricsStatus.REQUESTED, "task-1", 1, NOW.minus(Duration.ofDays(2)), apiNote);

        service.apply(metricsJob("task-1", "p1", "p2"),
                json("{\"metrics\":[{\"publication_id\":\"p1\",\"note\":\"\"},{\"publication_id\":\"p2\"}]}"), json("{}"));

        assertThat(store.get("p1").note()).isEqualTo(apiNote);
        assertThat(store.get("p2").note()).isEqualTo(apiNote);
    }

    @Test
    void anOrdinaryNoteOfAnotherMeasureIsNotTakenAsTheApiNote() {
        stored("p1", MetricsStatus.REQUESTED, "task-1", 1, NOW.minus(Duration.ofDays(2)), "otra nota");
        stored("p2", MetricsStatus.REQUESTED, "task-1", 1, NOW.minus(Duration.ofDays(2)), null);

        service.apply(metricsJob("task-1", "p1", "p2"),
                json("{\"metrics\":[{\"publication_id\":\"p1\",\"note\":\"Visto\"},{\"publication_id\":\"p2\",\"note\":\"Visto\"}]}"),
                json("{}"));

        assertThat(store.get("p1").note()).isEqualTo("Visto");
        assertThat(store.get("p2").note()).isEqualTo("Visto");
    }

    @Test
    void aPublicationWithoutMetricsInTheAnswerFailsOnlyIfItStillWaitsForThisTask() {
        stored("p1", MetricsStatus.REQUESTED, "task-1", 1, NOW.minus(Duration.ofDays(2)), null);
        stored("p2", MetricsStatus.REQUESTED, "task-1", 2, NOW.minus(Duration.ofDays(2)), null);
        stored("p3", MetricsStatus.REQUESTED, "task-9", 1, NOW.minus(Duration.ofDays(2)), null);

        service.apply(metricsJob("task-1", "p1", "p2", "p3"), json("{\"metrics\":[{\"publication_id\":\"p1\"}]}"), json("{}"));

        assertThat(store.get("p1").status()).isEqualTo(MetricsStatus.DONE);
        MetricsEntry p2 = store.get("p2");
        assertThat(p2.status()).isEqualTo(MetricsStatus.FAILED);
        assertThat(p2.attempts()).isEqualTo(2);
        assertThat(p2.note()).isEqualTo("Claude no devolvió sus métricas");
        assertThat(store.get("p3").status()).as("de otra tarea").isEqualTo(MetricsStatus.REQUESTED);
    }

    // ------------------------------------------------------------------ count: los números de la respuesta

    @Test
    void theNumbersAcceptZeroAndTheLargestAllowedValueAndNothingElse() {
        assertThat(service.apply(metricsJob("task-1", "p1"),
                json("{\"metrics\":[{\"publication_id\":\"p1\",\"views\":0,\"reach\":1000000000}]}"), json("{}")))
                .isEqualTo("Métricas guardadas de 1 publicación");
        assertThat(store.get("p1").views()).isEqualTo(0L);
        assertThat(store.get("p1").reach()).isEqualTo(1_000_000_000L);
    }

    @Test
    void aNumberOutOfRangeOrNotAnIntegerIsRefusedWithItsField() {
        assertThatThrownBy(() -> service.apply(metricsJob("task-1", "p1"),
                json("{\"metrics\":[{\"publication_id\":\"p1\",\"views\":-1}]}"), json("{}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("«views» de «p1» tiene que ser un número entero o null");
        assertThatThrownBy(() -> service.apply(metricsJob("task-1", "p1"),
                json("{\"metrics\":[{\"publication_id\":\"p1\",\"reach\":1000000001}]}"), json("{}")))
                .hasMessage("«reach» de «p1» tiene que ser un número entero o null");
        assertThatThrownBy(() -> service.apply(metricsJob("task-1", "p1"),
                json("{\"metrics\":[{\"publication_id\":\"p1\",\"likes\":1.5}]}"), json("{}")))
                .hasMessage("«likes» de «p1» tiene que ser un número entero o null");
        assertThatThrownBy(() -> service.apply(metricsJob("task-1", "p1"),
                json("{\"metrics\":[{\"publication_id\":\"p1\",\"saves\":\"12\"}]}"), json("{}")))
                .hasMessage("«saves» de «p1» tiene que ser un número entero o null");
    }

    @Test
    void aNumberThatReturnsIsTheNumberAndNotZero() {
        service.apply(metricsJob("task-1", "p1"), json("{\"metrics\":[{\"publication_id\":\"p1\",\"views\":42}]}"), json("{}"));

        assertThat(store.get("p1").views()).isEqualTo(42L);
    }

    // ------------------------------------------------------------------ onFailed y failed

    @Test
    void whenTheTaskFailsEveryMeasureStillWaitingForItIsMarkedFailedWithTheReason() {
        stored("p1", MetricsStatus.REQUESTED, "task-1", 2, NOW.minus(Duration.ofDays(2)), null);
        stored("p2", MetricsStatus.REQUESTED, "task-1", 1, NOW.minus(Duration.ofDays(2)), null);
        stored("p3", MetricsStatus.REQUESTED, "task-9", 1, NOW.minus(Duration.ofDays(2)), null);
        stored("p4", MetricsStatus.DONE, "task-1", 1, NOW.minus(Duration.ofDays(2)), null);

        service.onFailed(metricsJob("task-1", "p1", "p2", "p3", "p4"), "Chrome se cerró");

        MetricsEntry p1 = store.get("p1");
        assertThat(p1.status()).isEqualTo(MetricsStatus.FAILED);
        assertThat(p1.attempts()).isEqualTo(2);
        assertThat(p1.requestedAt()).isEqualTo(NOW.minus(Duration.ofDays(2)));
        assertThat(p1.taskId()).isEqualTo("task-1");
        assertThat(p1.note()).isEqualTo("Chrome se cerró");
        assertThat(store.get("p2").status()).isEqualTo(MetricsStatus.FAILED);
        assertThat(store.get("p3").status()).as("de otra tarea").isEqualTo(MetricsStatus.REQUESTED);
        assertThat(store.get("p4").status()).as("ya medida").isEqualTo(MetricsStatus.DONE);
    }

    @Test
    void aVeryLongReasonIsKeptInAFiveHundredCharacterNote() {
        stored("p1", MetricsStatus.REQUESTED, "task-1", 1, NOW.minus(Duration.ofDays(2)), null);

        service.onFailed(metricsJob("task-1", "p1"), "x".repeat(600));

        assertThat(store.get("p1").note()).hasSize(500);
    }

    // ------------------------------------------------------------------ forAi

    @Test
    void theBalanceSeesOnlyTheMeasuredNumbersAndWhenTheyWereMeasured() {
        store.put("p1", new MetricsEntry("p1", MetricsStatus.DONE, null, 1, NOW.minus(Duration.ofDays(2)), NOW,
                120L, 80L, 6L, null, 2L, 1L, null));

        Map<String, Object> m = service.forAi("p1");

        assertThat(m).containsEntry("measured_at", NOW.toString())
                .containsEntry("views", 120L).containsEntry("reach", 80L).containsEntry("likes", 6L)
                .containsEntry("saves", 2L).containsEntry("shares", 1L).containsKey("comments");
        assertThat(m.get("comments")).isNull();
    }

    @Test
    void aMeasureThatIsStillWaitingOrIsMissingGivesNothingToTheBalance() {
        stored("p1", MetricsStatus.REQUESTED, "task-1", 1, NOW.minus(Duration.ofDays(2)), null);

        assertThat(service.forAi("p1")).isEmpty();
        assertThat(service.forAi("nada")).isEmpty();
    }

    @Test
    void aMeasureWithoutItsMomentKeepsTheMomentEmpty() {
        store.put("p1", new MetricsEntry("p1", MetricsStatus.DONE, null, 1, NOW.minus(Duration.ofDays(2)), null,
                5L, null, null, null, null, null, null));

        assertThat(service.forAi("p1")).containsEntry("measured_at", null).containsEntry("views", 5L);
    }
}
