package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.PublerAccountRepository;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationRepository;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.PublishJob;
import com.socialhub.publishing.domain.PublishJobRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Qué publicaciones ocupan hueco en una cuenta de Publer: solo las de las marcas que la usan. */
class PublerCapacityTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    private final PublishJobRepository jobs = mock(PublishJobRepository.class);
    private final PublicationRepository publications = mock(PublicationRepository.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final PublerAccountRepository accounts = mock(PublerAccountRepository.class);
    private final PublerCapacity capacity = new PublerCapacity(jobs, publications, promotions, accounts, 10);

    private void scheduledJobFor(String id, String promotion) {
        var p = Publication.builder().id(id).promotionId(promotion).platform(Platform.INSTAGRAM).type("Reel").title("t")
                .scheduledOn(LocalDate.of(2026, 12, 20)).scheduledTime(LocalTime.of(19, 0)).status(PublicationStatus.SCHEDULED)
                .hashtags("").build();
        when(publications.findById(id)).thenReturn(Optional.of(p));
        var job = PublishJob.start(id, NOW, 1);
        job.trying(0, "Publer", NOW);
        job.scheduled("ext-" + id, null, NOW);
        allJobs.add(job);
    }

    private final java.util.List<PublishJob> allJobs = new java.util.ArrayList<>();

    @org.junit.jupiter.api.BeforeEach
    void theRepositoryAnswersOnlyForTheStatusesAsked() {
        when(jobs.withStatus(any())).thenAnswer(inv -> allJobs.stream()
                .filter(j -> ((java.util.Collection<?>) inv.getArgument(0)).contains(j.getStatus())).toList());
    }

    @Test
    void aPublicationOfABrandThatUsesTheAccountTakesASlot() {
        when(accounts.brandsUsing("El DeLito", Platform.INSTAGRAM)).thenReturn(List.of("el-delito"));
        when(promotions.brandOf("promo-delito")).thenReturn("el-delito");
        scheduledJobFor("p1", "promo-delito");
        assertThat(capacity.used("El DeLito", Platform.INSTAGRAM, null, NOW)).isEqualTo(1);
    }

    @Test
    void aPublicationOfAnotherBrandDoesNotTakeASlotOfTheAccount() {
        when(accounts.brandsUsing("El DeLito", Platform.INSTAGRAM)).thenReturn(List.of("el-delito"));
        when(promotions.brandOf("promo-delito")).thenReturn("el-delito");
        when(promotions.brandOf("promo-litoques")).thenReturn("litoques");
        scheduledJobFor("p1", "promo-delito");
        scheduledJobFor("p2", "promo-litoques");
        assertThat(capacity.used("El DeLito", Platform.INSTAGRAM, null, NOW)).isEqualTo(1);
    }

    private void cancelledJobWithFlag(String id, String flag) {
        var p = Publication.builder().id(id).promotionId("promo-delito").platform(Platform.INSTAGRAM).type("Reel").title("t")
                .scheduledOn(LocalDate.of(2026, 12, 20)).scheduledTime(LocalTime.of(19, 0)).status(PublicationStatus.CANCELLED)
                .flag(flag).hashtags("").build();
        when(publications.findById(id)).thenReturn(Optional.of(p));
        var job = PublishJob.start(id, NOW, 1);
        job.trying(0, "Publer", NOW);
        job.scheduled("ext-" + id, null, NOW);
        job.cancel("cancelada", NOW);
        allJobs.add(job);
    }

    private void theAccountBelongsToTheBrand() {
        when(accounts.brandsUsing("El DeLito", Platform.INSTAGRAM)).thenReturn(List.of("el-delito"));
        when(promotions.brandOf("promo-delito")).thenReturn("el-delito");
    }

    @Test
    void aCancelledOneStillInPublerKeepsTakingASlot() {
        theAccountBelongsToTheBrand();
        cancelledJobWithFlag("p1", PublishingEngine.STILL_SCHEDULED + "Publer: bórrala allí a mano");
        assertThat(capacity.used("El DeLito", Platform.INSTAGRAM, null, NOW)).isEqualTo(1);
    }

    @Test
    void aCancelledOneWaitingToBeRemovedKeepsTakingASlot() {
        theAccountBelongsToTheBrand();
        cancelledJobWithFlag("p1", PublishingEngine.PENDING_REMOVAL_FLAG);
        assertThat(capacity.used("El DeLito", Platform.INSTAGRAM, null, NOW)).isEqualTo(1);
    }

    @Test
    void aCancelledOneWithoutAFlagOrWithAnotherFlagFreesItsSlot() {
        theAccountBelongsToTheBrand();
        cancelledJobWithFlag("p1", null);
        cancelledJobWithFlag("p2", "otro aviso");
        cancelledJobWithFlag("p3", PublishingEngine.STILL_SCHEDULED + "Instagram: bórrala allí a mano");
        assertThat(capacity.used("El DeLito", Platform.INSTAGRAM, null, NOW)).isZero();
    }
}
