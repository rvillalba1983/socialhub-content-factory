package com.socialhub.publishing.application;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiOrders;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.PublishRouteId;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationFile;
import com.socialhub.publishing.domain.PublicationFileRepository;
import com.socialhub.publishing.domain.PublicationFilter;
import com.socialhub.publishing.domain.PublicationPage;
import com.socialhub.publishing.domain.PublicationRepository;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.PublishJob;
import com.socialhub.publishing.domain.PublishJobRepository;
import com.socialhub.settings.FixedMargin;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Todo lo que hace falta para probar el motor de publicación sin Spring: réplicas en memoria de los puertos secundarios
 * (tareas, publicaciones, archivos), un reloj que se mueve, vías con guion y un registro de lo que pasa fuera.
 */
final class EngineHarness {

    static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
    /** Ahora: 1 dic 2026, 11:00 en Madrid. */
    static final Instant START = Instant.parse("2026-12-01T10:00:00Z");

    final MutableClock clock = new MutableClock(START);
    final InMemoryJobs jobs = new InMemoryJobs();
    final InMemoryPublications publications = new InMemoryPublications();
    final InMemoryFiles files = new InMemoryFiles();
    final RecordingOrders orders = new RecordingOrders();
    final List<Object> events = new ArrayList<>();
    final PromotionQueries promotions = mock(PromotionQueries.class);
    final TransactionTemplate transactions = new TransactionTemplate(new NoopTransactions());
    final List<Route> routes = new ArrayList<>();
    Duration margin = Duration.ofMinutes(30);

    EngineHarness() {
        when(promotions.folderMap("promo")).thenReturn(Map.of());
    }

    PublishingEngine engine() {
        return new PublishingEngine(jobs, publications, files, promotions, List.copyOf(routes), events::add, transactions,
                orders, clock, FixedMargin.of(margin));
    }

    Route route(PublishRouteId id) {
        Route r = new Route(id, this);
        routes.add(r);
        return r;
    }

    /** Una publicación programada para dentro de {@code hours} horas (hora de Madrid del reloj actual). */
    Publication scheduledIn(Duration in) {
        return publicationAt(in, PublicationStatus.SCHEDULED);
    }

    Publication publicationAt(Duration in, PublicationStatus status) {
        var local = clock.instant().plus(in).atZone(MADRID);
        Publication p = Publication.builder().id("p1").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel")
                .title("Poema").scheduledOn(LocalDate.from(local)).scheduledTime(LocalTime.from(local).withSecond(0).withNano(0))
                .status(status).confirmation(status == PublicationStatus.PUBLISHED ? "Vista" : null).caption("Texto")
                .hashtags("#a").build();
        publications.put(p);
        return p;
    }

    PublishJob job(String publicationId) { return jobs.find(publicationId).orElseThrow(); }

    /** Cambia un trabajo ya guardado como lo haría otra parte de la aplicación, sin contar como guardado del motor. */
    void edit(String publicationId, java.util.function.Consumer<PublishJob> change) {
        PublishJob job = job(publicationId);
        change.accept(job);
        jobs.put(job);
    }

    // ------------------------------------------------------------------ Reloj

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) { this.now = now; }

        void advance(Duration d) { now = now.plus(d); }

        void set(Instant t) { now = t; }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    // ------------------------------------------------------------------ Transacciones: no hacen nada

    static final class NoopTransactions implements PlatformTransactionManager {
        @Override public TransactionStatus getTransaction(TransactionDefinition definition) { return new SimpleTransactionStatus(); }
        @Override public void commit(TransactionStatus status) {}
        @Override public void rollback(TransactionStatus status) {}
    }

    // ------------------------------------------------------------------ Réplicas en memoria

    static final class InMemoryJobs implements PublishJobRepository {
        final Map<String, PublishJob> byPublication = new LinkedHashMap<>();
        int saves;
        /** Si no es nulo, guardar falla con esto (la base de datos se cayó). */
        RuntimeException failOnSave;
        /** Si no es nulo, listar por estado falla con esto. */
        RuntimeException failOnList;

        /** Como una base de datos: lo guardado es una copia, y lo que se lee también. Quien no guarda, no deja rastro. */
        static PublishJob copy(PublishJob j) {
            return new PublishJob(j.getPublicationId(), j.getStatus(), j.getRouteIndex(), j.getRoute(), j.getTaskId(), j.getLateTaskIds(),
                    j.getExternalId(), j.getUrl(), j.getNextTryAt(), j.getAttempts(), j.getLastError(), j.getManualFile(),
                    j.getPublishStartedAt(), j.getPreflightAt(), j.getLog(), j.getCreatedAt(), j.getUpdatedAt(), j.getVersion());
        }

        @Override public Optional<PublishJob> find(String publicationId) { return Optional.ofNullable(byPublication.get(publicationId)).map(InMemoryJobs::copy); }

        @Override public List<PublishJob> withStatus(Collection<PublishJob.Status> statuses) {
            if (failOnList != null) throw failOnList;
            return byPublication.values().stream().filter(j -> statuses.contains(j.getStatus())).map(InMemoryJobs::copy).collect(Collectors.toList());
        }

        @Override public void save(PublishJob job) {
            if (failOnSave != null) throw failOnSave;
            saves++;
            byPublication.put(job.getPublicationId(), copy(job));
        }

        void put(PublishJob job) { byPublication.put(job.getPublicationId(), copy(job)); }
    }

    static final class InMemoryPublications implements PublicationRepository {
        final Map<String, Publication> byId = new LinkedHashMap<>();
        final Map<String, List<Publication.StatusChange>> history = new LinkedHashMap<>();
        int saves;

        void put(Publication p) { byId.put(p.getId(), p); }

        @Override public Optional<Publication> findById(String id) { return Optional.ofNullable(byId.get(id)); }

        @Override public boolean exists(String id) { return byId.containsKey(id); }

        @Override public Publication save(Publication publication) {
            saves++;
            byId.put(publication.getId(), publication);
            history.computeIfAbsent(publication.getId(), k -> new ArrayList<>()).addAll(publication.drainPendingChanges());
            return publication;
        }

        @Override public List<Publication.StatusChange> historyOf(String publicationId) {
            return history.getOrDefault(publicationId, List.of());
        }

        @Override public PublicationPage find(PublicationFilter filter, long offset, int limit) { throw new UnsupportedOperationException(); }
        @Override public List<Publication> findAll() { return List.copyOf(byId.values()); }
        @Override public List<Publication> findFlagged() { return byId.values().stream().filter(p -> p.getFlag() != null).toList(); }
        @Override public Map<String, Long> countByPromotion(PublicationStatus status) { throw new UnsupportedOperationException(); }
        @Override public List<Publication> findByPromotionAndStatus(String promotionId, PublicationStatus status) {
            return byId.values().stream().filter(p -> p.getPromotionId().equals(promotionId) && p.getStatus() == status).toList();
        }
        @Override public List<Publication> findFlagged(String promotionId) {
            return byId.values().stream().filter(p -> p.getFlag() != null && p.getPromotionId().equals(promotionId)).toList();
        }
    }

    static final class InMemoryFiles implements PublicationFileRepository {
        final Map<String, List<PublicationFile>> byPublication = new LinkedHashMap<>();

        @Override public List<PublicationFile> files(String publicationId) { return byPublication.getOrDefault(publicationId, List.of()); }

        @Override public Set<String> withFiles(Collection<String> publicationIds) {
            return publicationIds.stream().filter(id -> !files(id).isEmpty()).collect(Collectors.toSet());
        }

        @Override public boolean add(String publicationId, PublicationFile file) {
            List<PublicationFile> list = byPublication.computeIfAbsent(publicationId, k -> new ArrayList<>());
            // Como el puerto: si ya estaba asociado, no hace nada y devuelve false
            if (list.stream().anyMatch(f -> f.path().equals(file.path()))) return false;
            return list.add(file);
        }

        @Override public boolean remove(String publicationId, String path) {
            return byPublication.getOrDefault(publicationId, new ArrayList<>()).removeIf(f -> f.path().equals(path));
        }
    }

    /** Los encargos a Claude que pide SocialHub: se anotan y se les da un número. */
    static final class RecordingOrders implements AiOrders {
        final List<String> submitted = new ArrayList<>();
        Optional<Boolean> urgent = Optional.empty();

        @Override public Optional<Boolean> urgentOf(String taskId) { return urgent; }
        @Override public Optional<String> promotionOf(String taskId) { return Optional.of("promo"); }
        @Override public String submit(String promotionId, AiRequestType type, String title, String goal, List<String> inputs) {
            throw new UnsupportedOperationException();
        }
        @Override public String submitInternal(String promotionId, AiRequestType type, String title, String goal, List<String> inputs) {
            submitted.add(type + " · " + title + " · " + inputs);
            return "task-" + submitted.size();
        }
        @Override public int supersede(String promotionId, AiRequestType type, String inputId, String exceptTaskId, String reason) {
            throw new UnsupportedOperationException();
        }
        @Override public boolean inProgress(String promotionId, AiRequestType type, String inputId) { return false; }
    }

    // ------------------------------------------------------------------ Vías con guion

    /** Una vía que responde lo que se le diga y anota lo que se le pide. */
    static final class Route implements PublishRoute {
        final PublishRouteId id;
        final EngineHarness h;
        boolean configured = true;
        boolean applies = true;
        boolean publishesAtTime;
        /** Cuánto antes de la hora de la publicación deja de servir. */
        Duration lastBefore = Duration.ofMinutes(30);
        /** Cuánto antes de la hora es el corte previo. */
        Duration cutoffBefore = Duration.ofHours(8);
        Function<Publication, Outcome> schedule;
        Function<Publication, Optional<Outcome>> check = p -> Optional.empty();
        Function<Publication, Outcome> preflight = p -> new Outcome.Scheduled(null, null);
        Function<Publication, Outcome> publish = p -> new Outcome.Failed("la vía no publica por sí misma");
        BiFunction<Publication, PublishJob, Boolean> unschedule = (p, j) -> false;
        BiFunction<Publication, PublishJob, Boolean> requestRemoval = (p, j) -> false;
        RuntimeException failOnCleanup;
        RuntimeException failOnWithdraw;
        final List<String> calls = new ArrayList<>();

        Route(PublishRouteId id, EngineHarness h) {
            this.id = id;
            this.h = h;
            this.schedule = p -> new Outcome.Scheduled("ext-" + id.name(), null);
        }

        @Override public PublishRouteId id() { return id; }
        @Override public boolean configured() { return configured; }
        @Override public boolean applies(Publication publication) { return applies; }
        @Override public Instant lastMoment(Instant scheduledAt) { return scheduledAt.minus(lastBefore); }
        @Override public Instant cutoff(Publication publication) { return publication.scheduledAt().minus(cutoffBefore); }
        @Override public boolean publishesAtTime() { return publishesAtTime; }
        @Override public Outcome schedule(Publication p, PublishJob job, Instant now) {
            calls.add("schedule");
            return schedule.apply(p);
        }
        @Override public Optional<Outcome> check(Publication p, PublishJob job, Instant now) {
            calls.add("check");
            return check.apply(p);
        }
        @Override public Outcome preflight(Publication p, PublishJob job, Instant now) {
            calls.add("preflight");
            return preflight.apply(p);
        }
        @Override public Outcome publish(Publication p, PublishJob job, Instant now) {
            calls.add("publish");
            return publish.apply(p);
        }
        @Override public void cleanup(Publication p) {
            calls.add("cleanup");
            if (failOnCleanup != null) throw failOnCleanup;
        }
        @Override public boolean unschedule(Publication p, PublishJob job) {
            calls.add("unschedule");
            return unschedule.apply(p, job);
        }
        @Override public boolean requestRemoval(Publication p, PublishJob job) {
            calls.add("requestRemoval");
            return requestRemoval.apply(p, job);
        }
        @Override public void withdrawPending(Publication p, PublishJob job) {
            calls.add("withdrawPending");
            if (failOnWithdraw != null) throw failOnWithdraw;
        }
    }
}
