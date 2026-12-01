package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.socialhub.platform.DomainException;
import com.socialhub.production.domain.events.ProductionEvents.ReviewApproved;
import com.socialhub.production.domain.events.ProductionEvents.SwitchedToManual;
import com.socialhub.production.domain.events.ProductionEvents.TaskCancelledByHand;
import com.socialhub.promotion.PromotionCommands;
import com.socialhub.promotion.domain.BrandDraft;
import com.socialhub.promotion.domain.PromotionDraft;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationRepository;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.RejectionReason;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.ApplicationModuleTest.BootstrapMode;
import org.springframework.modulith.test.Scenario;
import org.springframework.transaction.support.TransactionTemplate;

/** Módulo de publicaciones con sus dependencias: reacciona a los eventos de producción sin que esta intervenga. */
@ApplicationModuleTest(mode = BootstrapMode.ALL_DEPENDENCIES)
@org.springframework.test.context.TestPropertySource(properties = {
        "socialhub.data-dir=target/it/${random.uuid}",
        "socialhub.postgres.port=0",
        "socialhub.postgres.runtime-dir=target/pg-runtime",
        "socialhub.demo.simulate=false",
        "socialhub.default-mode=REAL",
        "socialhub.ai.auto-initial-delay-millis=3600000",
        "socialhub.ai.initial-delay-millis=3600000",
        "socialhub.publishing.initial-delay-millis=3600000"
})
@org.springframework.context.annotation.Import(com.socialhub.PinnedClock.class)
class PublishingModuleTest {

    @Autowired PromotionCommands promotionService;
    @Autowired PublishingService publishing;
    @Autowired PublishingQueriesService queries;
    @Autowired PublicationRepository repository;
    @Autowired TransactionTemplate transactions;
    @Autowired QualityService quality;

    private String promotion() {
        var brand = promotionService.createBrand(new BrandDraft("Marca de prueba", "@prueba", "#336699"));
        return promotionService.createPromotion(new PromotionDraft(brand.id(), "Promoción de prueba", null, null, null, null,
                LocalDate.now().plusDays(1), LocalDate.now().plusDays(30), "ACTIVE", null, null, null, null, null, null,
                null, null, null)).id();
    }

    private Publication publication(String promotionId, PublicationStatus status) {
        return publication(promotionId, status, Platform.INSTAGRAM);
    }

    private Publication publication(String promotionId, PublicationStatus status, Platform platform) {
        return publishing.create(promotionId, new Publication.Details(platform, "Reel", "Poema",
                LocalDate.now().plusDays(5), LocalTime.NOON, "Europe/Madrid", "Publer", null, "Texto", "#poesia"), status);
    }

    /** Programada (sin pasar por Publer): el choque de horario solo mira el estado y la hora. */
    private Publication scheduled(String promotionId, Platform platform) {
        String id = publication(promotionId, PublicationStatus.DRAFT, platform).getId();
        transactions.executeWithoutResult(t -> {
            Publication p = repository.findById(id).orElseThrow();
            p.moveTo(PublicationStatus.IN_REVIEW);
            p.moveTo(PublicationStatus.APPROVED);
            p.moveTo(PublicationStatus.SCHEDULED);
            repository.save(p);
        });
        return repository.findById(id).orElseThrow();
    }

    private String inReview(String promotionId) {
        String id = publication(promotionId, PublicationStatus.DRAFT).getId();
        transactions.executeWithoutResult(t -> {
            Publication p = repository.findById(id).orElseThrow();
            p.moveTo(PublicationStatus.IN_REVIEW);
            repository.save(p);
        });
        return id;
    }

    @Test
    void publicationsOnTheirWayWithoutSixHoursOfMarginAreListed() {
        String promotion = promotion();
        String id = publication(promotion, PublicationStatus.IN_PRODUCTION).getId();
        publication(promotion, PublicationStatus.IDEA);
        assertThat(queries.withoutMargin(java.time.Instant.now())).extracting(PublishingQueriesService.WithoutMargin::publicationId)
                .doesNotContain(id);
        // Cinco días después (a las 12:00 en España) ya no quedan 6 horas: solo sale la que va camino de publicarse
        var later = java.time.Instant.now().plus(java.time.Duration.ofDays(6));
        assertThat(queries.withoutMargin(later)).extracting(PublishingQueriesService.WithoutMargin::publicationId).contains(id);
        assertThat(queries.withoutMargin(later).stream().filter(w -> w.promotionId().equals(promotion))).hasSize(1);
    }

    @Test
    void theMarginDependsOnTheNetworkOfThePublication() {
        String promotion = promotion();
        String instagram = publication(promotion, PublicationStatus.IN_PRODUCTION, Platform.INSTAGRAM).getId();
        var tiktokPublication = publication(promotion, PublicationStatus.IN_PRODUCTION, Platform.TIKTOK);
        // Dos horas antes de su hora: a Instagram (30 min) aún le queda margen; a TikTok (8 h por defecto) ya no
        var twoHoursBefore = tiktokPublication.scheduledAt().minus(java.time.Duration.ofHours(2));
        assertThat(queries.withoutMargin(twoHoursBefore).stream().filter(w -> w.promotionId().equals(promotion)))
                .extracting(PublishingQueriesService.WithoutMargin::publicationId, PublishingQueriesService.WithoutMargin::platform)
                .containsExactly(org.assertj.core.api.Assertions.tuple(tiktokPublication.getId(), "TIKTOK"));
        // Diez minutos antes: ya no le queda a ninguna de las dos
        var tenMinutesBefore = tiktokPublication.scheduledAt().minus(java.time.Duration.ofMinutes(10));
        assertThat(queries.withoutMargin(tenMinutesBefore).stream().filter(w -> w.promotionId().equals(promotion)))
                .extracting(PublishingQueriesService.WithoutMargin::publicationId).contains(instagram, tiktokPublication.getId());
    }

    @Test
    void anApprovedReviewApprovesThePublicationsInReview(Scenario scenario) {
        String promotionId = promotion();
        String id = inReview(promotionId);
        // Sin archivos, el control de calidad avisa: Raúl lo acepta a mano para que no bloquee la aprobación
        quality.accept(id, "FILES_MISSING", "Prueba del módulo");

        scenario.publish(new ReviewApproved("t-1", promotionId))
                .andWaitForStateChange(() -> queries.find(id).orElseThrow().getStatus(),
                        status -> status == PublicationStatus.APPROVED)
                .andVerify(status -> assertThat(status).isEqualTo(PublicationStatus.APPROVED));
    }

    @Test
    void anApprovedReviewDoesNotApproveAPublicationWithOpenQualityIssues(Scenario scenario) {
        String promotionId = promotion();
        String id = inReview(promotionId);

        scenario.publish(new ReviewApproved("t-3", promotionId))
                .andWaitForStateChange(() -> queries.find(id).orElseThrow().getFlag(),
                        flag -> PublishingService.QUALITY_FLAG.equals(flag))
                .andVerify(flag -> assertThat(queries.find(id).orElseThrow().getStatus())
                        .isEqualTo(PublicationStatus.IN_REVIEW));
    }

    @Test
    void switchingToManualMarksTheFlaggedPublicationsWithTheReadme(Scenario scenario) {
        String promotionId = promotion();
        Publication p = publication(promotionId, PublicationStatus.DRAFT);
        transactions.executeWithoutResult(t -> {
            Publication stored = repository.findById(p.getId()).orElseThrow();
            stored.flag("Error al programar");
            repository.save(stored);
        });

        scenario.publish(new SwitchedToManual("t-2", promotionId))
                .andWaitForStateChange(() -> queries.find(p.getId()).orElseThrow().getFlag(),
                        flag -> PublishingService.MANUAL_FLAG.equals(flag))
                .andVerify(flag -> assertThat(flag).isEqualTo(PublishingService.MANUAL_FLAG));
    }

    @Test
    void cancellingByHandTheOrderToDeleteFromPublerLeavesTheEntryToRaul(Scenario scenario) {
        String promotionId = promotion();
        Publication p = publication(promotionId, PublicationStatus.DRAFT);
        publishing.changeStatus(p.getId(), PublicationStatus.CANCELLED, RejectionReason.TONE, "Prueba");
        transactions.executeWithoutResult(t -> {
            Publication stored = repository.findById(p.getId()).orElseThrow();
            stored.flag(PublishingEngine.PENDING_REMOVAL_FLAG);
            repository.save(stored);
        });

        scenario.publish(new TaskCancelledByHand("cancel-1", "AI_PUBLER_CANCEL", List.of(p.getId())))
                .andWaitForStateChange(() -> queries.find(p.getId()).orElseThrow().getFlag(),
                        flag -> flag != null && flag.startsWith(PublishingEngine.STILL_SCHEDULED))
                .andVerify(flag -> assertThat(flag).contains("bórrala allí a mano"));
    }

    @Test
    void aCancelledPublicationWhoseEntryIsBeingDeletedCannotGoBackToIdea() {
        String promotionId = promotion();
        Publication p = publication(promotionId, PublicationStatus.DRAFT);
        publishing.changeStatus(p.getId(), PublicationStatus.CANCELLED, RejectionReason.TONE, "Prueba");
        transactions.executeWithoutResult(t -> {
            Publication stored = repository.findById(p.getId()).orElseThrow();
            stored.flag(PublishingEngine.PENDING_REMOVAL_FLAG);
            repository.save(stored);
        });

        assertThatThrownBy(() -> publishing.changeStatus(p.getId(), PublicationStatus.IDEA, null, null))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("borrado pendiente");
    }

    @Test
    void aPendingDeletionInPublerIsListedInTheAlerts() {
        String promotionId = promotion();
        Publication p = publication(promotionId, PublicationStatus.DRAFT);
        publishing.changeStatus(p.getId(), PublicationStatus.CANCELLED, RejectionReason.TONE, "Prueba");
        transactions.executeWithoutResult(t -> {
            Publication stored = repository.findById(p.getId()).orElseThrow();
            stored.flag(PublishingEngine.PENDING_REMOVAL_FLAG);
            repository.save(stored);
        });

        assertThat(queries.publishAlerts()).anySatisfy(a -> {
            assertThat(a.publicationId()).isEqualTo(p.getId());
            assertThat(a.title()).startsWith("Pendiente de borrar en Publer");
        });
    }

    @Test
    void twoScheduledAtTheSameTimeInTheSameBrandAndNetworkAreListedAsAClash() {
        String promotionId = promotion();
        Publication first = scheduled(promotionId, Platform.INSTAGRAM);
        Publication second = scheduled(promotionId, Platform.INSTAGRAM);
        scheduled(promotionId, Platform.TIKTOK); // otra red: no choca
        scheduled(promotion(), Platform.INSTAGRAM); // otra marca: no choca

        var clashes = queries.publishAlerts().stream().filter(a -> a.title().startsWith("Choque de horario")).toList();
        assertThat(clashes).hasSize(1);
        assertThat(clashes.getFirst().publicationId()).isIn(first.getId(), second.getId());
        assertThat(clashes.getFirst().detail()).contains("Ninguna se mueve sola");
    }
}
