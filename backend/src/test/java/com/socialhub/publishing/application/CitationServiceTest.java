package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.socialhub.platform.NotFoundException;
import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.publishing.PublicationCitations.Declared;
import com.socialhub.publishing.domain.Citation;
import com.socialhub.publishing.domain.CitationRepository;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationFilter;
import com.socialhub.publishing.domain.PublicationPage;
import com.socialhub.publishing.domain.PublicationRepository;
import com.socialhub.publishing.domain.PublicationStatus;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/** Declarar citas sin Spring: réplicas en memoria de los puertos, como en el resto del módulo. */
class CitationServiceTest {

    /** Réplica en memoria de las publicaciones; el servicio solo pregunta si una existe. */
    static final class Publications implements PublicationRepository {
        final Map<String, Publication> byId = new HashMap<>();

        @Override public Optional<Publication> findById(String id) { return Optional.ofNullable(byId.get(id)); }
        @Override public PublicationPage find(PublicationFilter filter, long offset, int limit) { throw new UnsupportedOperationException(); }
        @Override public List<Publication> findAll() { throw new UnsupportedOperationException(); }
        @Override public List<Publication> findFlagged() { throw new UnsupportedOperationException(); }
        @Override public Map<String, Long> countByPromotion(PublicationStatus status) { throw new UnsupportedOperationException(); }
        @Override public List<Publication> findByPromotionAndStatus(String promotionId, PublicationStatus status) { throw new UnsupportedOperationException(); }
        @Override public List<Publication> findFlagged(String promotionId) { throw new UnsupportedOperationException(); }
        @Override public boolean exists(String id) { throw new UnsupportedOperationException(); }
        @Override public Publication save(Publication publication) { throw new UnsupportedOperationException(); }
        @Override public List<Publication.StatusChange> historyOf(String publicationId) { throw new UnsupportedOperationException(); }
    }

    /** Réplica en memoria del almacén de citas por publicación. */
    static final class MemoryCitations implements CitationRepository {
        final Map<String, List<Citation>> byPublication = new HashMap<>();

        @Override
        public List<Citation> citations(String publicationId) {
            return byPublication.getOrDefault(publicationId, List.of());
        }

        @Override
        public void replace(String publicationId, List<Citation> citations) {
            byPublication.put(publicationId, List.copyOf(citations));
        }
    }

    /** Registro de los eventos publicados, en el orden en que se publicaron. */
    static final class Events implements ApplicationEventPublisher {
        final List<Object> published = new ArrayList<>();

        @Override
        public void publishEvent(Object event) {
            published.add(event);
        }
    }

    private final Publications publications = new Publications();
    private final MemoryCitations citations = new MemoryCitations();
    private final Events events = new Events();
    private final CitationService service = new CitationService(publications, citations, events);

    private static List<Declared> declared(int n) {
        List<Declared> list = new ArrayList<>();
        for (int i = 1; i <= n; i++) list.add(new Declared("cita " + i, "f.txt", null));
        return list;
    }

    private void aKnownPublication(String id) {
        publications.byId.put(id, Publication.builder().id(id).promotionId("promo").platform(Platform.INSTAGRAM)
                .type("Reel").title("Título " + id).scheduledOn(LocalDate.of(2026, 12, 9))
                .scheduledTime(LocalTime.of(19, 0)).status(PublicationStatus.DRAFT).build());
    }

    @Test
    void twentyCitationsAreAcceptedAndKept() {
        aKnownPublication("p1");
        service.declare("p1", declared(20));
        assertThat(citations.citations("p1")).hasSize(20);
    }

    @Test
    void moreThanTwentyCitationsAreRefusedAndNothingIsSaved() {
        aKnownPublication("p1");
        assertThatThrownBy(() -> service.declare("p1", declared(21)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Demasiadas citas en una publicación (máximo 20)");
        assertThat(citations.citations("p1")).isEmpty();
        assertThat(events.published).isEmpty();
    }

    @Test
    void anUnknownPublicationIsNotFoundAndNothingIsSaved() {
        assertThatThrownBy(() -> service.declare("p9", declared(1)))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("No existe la publicación p9");
        assertThat(citations.citations("p9")).isEmpty();
        assertThat(events.published).isEmpty();
    }

    @Test
    void aKnownPublicationGetsItsCitationsReplacedAndAFactoryChangeIsPublished() {
        aKnownPublication("p1");
        service.declare("p1", List.of(new Declared("uno", "a.docx", "pág. 2"), new Declared("dos", "b.txt", null)));
        assertThat(citations.citations("p1"))
                .containsExactly(new Citation("uno", "a.docx", "pág. 2"), new Citation("dos", "b.txt", null));
        assertThat(events.published).containsExactly(new FactoryChanged("publication", "p1"));
    }

    @Test
    void anEmptyListRemovesTheCitationsAndAlsoPublishesTheChange() {
        aKnownPublication("p1");
        service.declare("p1", List.of(new Declared("uno", "a.docx", null)));
        service.declare("p1", List.of());
        assertThat(citations.citations("p1")).isEmpty();
        assertThat(events.published).containsExactly(
                new FactoryChanged("publication", "p1"), new FactoryChanged("publication", "p1"));
    }
}
