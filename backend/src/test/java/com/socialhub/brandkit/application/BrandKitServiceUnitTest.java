package com.socialhub.brandkit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.brandkit.KitFixtures;
import com.socialhub.brandkit.KitTemplateChecker;
import com.socialhub.brandkit.domain.BrandKit;
import com.socialhub.brandkit.domain.BrandKitRepository;
import com.socialhub.brandkit.domain.InvalidKitException;
import com.socialhub.brandkit.domain.KitCodec;
import com.socialhub.brandkit.domain.KitContent;
import com.socialhub.brandkit.domain.KitPiece;
import com.socialhub.brandkit.domain.KitStatus;
import com.socialhub.brandkit.domain.KitTemplate;
import com.socialhub.brandkit.domain.TemplatePngRender;
import com.socialhub.brandkit.domain.TemplatePreview;
import com.socialhub.brandkit.domain.TemplatePreviewer;
import com.socialhub.platform.DomainException;
import com.socialhub.platform.NotFoundException;
import com.socialhub.production.ProductionAiTasks;
import com.socialhub.promotion.PromotionQueries;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Proponer, aprobar y rechazar kits sin Spring: repositorio en memoria, motor de plantillas real y pintor de mentira. */
class BrandKitServiceUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-27T10:00:00Z");
    private static final byte[] PNG = {1, 2, 3};

    /** Repositorio en memoria con los mismos huecos que el real: un id por kit y la última versión por marca. */
    static class MemoryKits implements BrandKitRepository {
        final Map<Long, BrandKit> byId = new HashMap<>();
        final List<String> brands = new ArrayList<>(List.of("b1"));
        long seq = 0;

        @Override public BrandKit save(BrandKit kit) {
            long id = kit.id() == null ? ++seq : kit.id();
            BrandKit saved = new BrandKit(id, kit.brandId(), kit.version(), kit.status(), kit.kit(), kit.kitJson(), kit.comment(),
                    kit.sourceTaskId(), kit.createdAt(), kit.approvedAt());
            byId.put(id, saved);
            return saved;
        }
        @Override public Optional<BrandKit> find(long id) { return Optional.ofNullable(byId.get(id)); }
        @Override public Optional<BrandKit> findByStatus(String brandId, KitStatus status) {
            return byId.values().stream().filter(k -> k.brandId().equals(brandId) && k.status() == status).findFirst();
        }
        @Override public boolean brandExists(String brandId) { return brands.contains(brandId); }
        @Override public int nextVersion(String brandId) {
            return byId.values().stream().filter(k -> k.brandId().equals(brandId)).mapToInt(BrandKit::version).max().orElse(0) + 1;
        }
    }

    private final MemoryKits repo = new MemoryKits();
    private final KitCodec codec = mock(KitCodec.class);
    private final TemplatePreviewer previewer = mock(TemplatePreviewer.class);
    private final ProductionAiTasks aiTasks = mock(ProductionAiTasks.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final BrandKitService service = new BrandKitService(repo, codec, new KitTemplateChecker(), previewer, clock, aiTasks, promotions);

    private TemplatePngRender ok() { return new TemplatePngRender(PNG, List.of(), List.of()); }

    private KitContent given(KitContent content) {
        when(codec.read("json")).thenReturn(content);
        when(codec.write(content)).thenReturn("json-normalizado");
        when(previewer.preview(anyString(), anyInt())).thenReturn(ok());
        return content;
    }

    private BrandKit pending(KitContent content) {
        return repo.save(new BrandKit(null, "b1", 1, KitStatus.PENDING, content, "j", null, "task", NOW.minusSeconds(60), null));
    }

    // ------------------------------------------------------------------ check

    @Test
    void checkReturnsNoErrorsForAGoodKitAndPaintsEachTemplateAtThePreviewWidth() {
        var kit = given(KitFixtures.delito());
        assertThat(service.check("json")).isEmpty();
        verify(previewer, times(kit.templates().size())).preview(anyString(), org.mockito.ArgumentMatchers.eq(BrandKitService.PREVIEW_WIDTH));
    }

    @Test
    void checkReturnsTheCodecErrorsWhenTheJsonCannotBeRead() {
        when(codec.read("json")).thenThrow(new InvalidKitException(List.of("JSON roto")));
        assertThat(service.check("json")).containsExactly("JSON roto");
    }

    @Test
    void checkReturnsTheValidationErrorsWithoutPaintingAnything() {
        given(KitFixtures.with(List.of()));
        assertThat(service.check("json")).hasSize(1).first().asString().contains("entre 1 y 12 plantillas");
        verify(previewer, times(0)).preview(anyString(), anyInt());
    }

    @Test
    void aTemplateThatDoesNotPaintIsReportedWithTheReasonOrAGenericOne() {
        var kit = given(KitFixtures.delito());
        String first = kit.templates().getFirst().svg();
        when(previewer.preview(first, BrandKitService.PREVIEW_WIDTH)).thenReturn(new TemplatePngRender(null, List.of(), List.of("Sin fuente.", "Otra.")));
        List<String> errors = service.check("json");
        assertThat(errors).containsExactly("La plantilla «" + kit.templates().getFirst().id() + "» no se pinta: Sin fuente. Otra.");

        when(previewer.preview(first, BrandKitService.PREVIEW_WIDTH)).thenReturn(new TemplatePngRender(null, List.of(), List.of()));
        var service2 = new BrandKitService(repo, codec, new KitTemplateChecker(), previewer, clock, aiTasks, promotions);
        assertThat(service2.check("json")).containsExactly(
                "La plantilla «" + kit.templates().getFirst().id() + "» no se pinta: no se pudo generar la vista previa.");
    }

    @Test
    void aRenderWithErrorsButAPngIsAlsoAProblem() {
        var kit = given(KitFixtures.delito());
        when(previewer.preview(kit.templates().getFirst().svg(), BrandKitService.PREVIEW_WIDTH))
                .thenReturn(new TemplatePngRender(PNG, List.of(), List.of("Falla.")));
        assertThat(service.check("json")).hasSize(1).first().asString().endsWith("no se pinta: Falla.");
    }

    @Test
    void aWarningOnlyRenderIsNotAProblem() {
        var kit = given(KitFixtures.delito());
        when(previewer.preview(kit.templates().getFirst().svg(), BrandKitService.PREVIEW_WIDTH))
                .thenReturn(new TemplatePngRender(PNG, List.of("Aviso."), List.of()));
        assertThat(service.check("json")).isEmpty();
    }

    @Test
    void thePaintedPreviewsAreRememberedBySvgSoCheckingTwicePaintsOnce() {
        var kit = given(KitFixtures.delito());
        service.check("json");
        service.check("json");
        verify(previewer, times(kit.templates().size())).preview(anyString(), anyInt());
    }

    @Test
    void theMemoryOfPreviewsKeepsExactlySixtyFourAndForgetsTheEldestBeyondThat() {
        assertThat(BrandKitService.MAX_PAINTED).isEqualTo(64);
        when(previewer.preview(anyString(), anyInt())).thenReturn(ok());
        var exact = bigKit(64);
        service.previews(exact);
        service.previews(exact);
        verify(previewer, times(64)).preview(anyString(), anyInt());

        var over = bigKit(65);
        var other = new BrandKitService(repo, codec, new KitTemplateChecker(), previewer, clock, aiTasks, promotions);
        org.mockito.Mockito.clearInvocations(previewer);
        other.previews(over);
        other.previews(over);
        verify(previewer, times(130)).preview(anyString(), anyInt());
    }

    private static BrandKit bigKit(int templates) {
        var list = new ArrayList<KitTemplate>();
        for (int i = 0; i < templates; i++) list.add(new KitTemplate("t" + i, KitPiece.CITA, "T", "<svg id=\"" + i + "x" + templates + "\"/>", null));
        return new BrandKit(1L, "b1", 1, KitStatus.PENDING, KitFixtures.with(list), "j", null, null, NOW, null);
    }

    // ------------------------------------------------------------------ propose

    @Test
    void proposeNeedsTheBrandToExist() {
        assertThatThrownBy(() -> service.propose("nada", "json", null)).isInstanceOf(NotFoundException.class)
                .hasMessage("No existe la marca «nada».");
    }

    @Test
    void proposeRejectsAKitWithErrorsAndSavesNothing() {
        given(KitFixtures.with(List.of()));
        assertThatThrownBy(() -> service.propose("b1", "json", null)).isInstanceOf(InvalidKitException.class);
        assertThat(repo.byId).isEmpty();
    }

    @Test
    void proposeSavesAPendingKitWithTheNormalizedJsonTheNextVersionAndTheSource() {
        var kit = given(KitFixtures.delito());
        BrandKit saved = service.propose("b1", "json", "task-9");
        assertThat(saved.id()).isNotNull();
        assertThat(saved.status()).isEqualTo(KitStatus.PENDING);
        assertThat(saved.version()).isEqualTo(1);
        assertThat(saved.kit()).isEqualTo(kit);
        assertThat(saved.kitJson()).isEqualTo("json-normalizado");
        assertThat(saved.sourceTaskId()).isEqualTo("task-9");
        assertThat(saved.createdAt()).isEqualTo(NOW);
        assertThat(saved.comment()).isNull();
        assertThat(saved.approvedAt()).isNull();
    }

    @Test
    void aNewProposalSupersedesThePendingOneAndBumpsTheVersion() {
        given(KitFixtures.delito());
        BrandKit first = service.propose("b1", "json", null);
        BrandKit second = service.propose("b1", "json", null);
        assertThat(second.version()).isEqualTo(2);
        assertThat(repo.byId.get(first.id()).status()).isEqualTo(KitStatus.SUPERSEDED);
        assertThat(repo.byId.get(second.id()).status()).isEqualTo(KitStatus.PENDING);
    }

    // ------------------------------------------------------------------ approve

    @Test
    void approveMakesThePendingKitTheOneInForceAndSupersedesThePreviousApprovedOne() {
        var content = given(KitFixtures.delito());
        BrandKit old = repo.save(new BrandKit(null, "b1", 1, KitStatus.APPROVED, content, "j", "c", null, NOW.minusSeconds(900), NOW.minusSeconds(800)));
        BrandKit pend = repo.save(new BrandKit(null, "b1", 2, KitStatus.PENDING, content, "j", null, null, NOW.minusSeconds(60), null));

        BrandKit approved = service.approve(pend.id());

        assertThat(approved.status()).isEqualTo(KitStatus.APPROVED);
        assertThat(approved.approvedAt()).isEqualTo(NOW);
        BrandKit superseded = repo.byId.get(old.id());
        assertThat(superseded.status()).isEqualTo(KitStatus.SUPERSEDED);
        assertThat(superseded.approvedAt()).isEqualTo(NOW.minusSeconds(800));
        assertThat(superseded.comment()).isEqualTo("c");
    }

    @Test
    void approveWithoutAPreviousApprovedKitWorks() {
        var pend = pending(given(KitFixtures.delito()));
        assertThat(service.approve(pend.id()).status()).isEqualTo(KitStatus.APPROVED);
    }

    @Test
    void approveChecksThatEveryTemplateStillPaintsAndExplainsWhy() {
        var content = given(KitFixtures.delito());
        var pend = pending(content);
        when(previewer.preview(content.templates().getFirst().svg(), BrandKitService.PREVIEW_WIDTH))
                .thenReturn(new TemplatePngRender(null, List.of(), List.of("Sin fuente.")));
        assertThatThrownBy(() -> service.approve(pend.id())).isInstanceOf(DomainException.class)
                .hasMessage("No se puede aprobar este kit: La plantilla «" + content.templates().getFirst().id()
                        + "» no se pinta: Sin fuente. Pide otra versión.");
        assertThat(repo.byId.get(pend.id()).status()).isEqualTo(KitStatus.PENDING);
    }

    @Test
    void approveOrRejectOfAKitThatIsNotPendingSaysWhatStateItIsIn() {
        var content = given(KitFixtures.delito());
        for (var entry : Map.of(KitStatus.APPROVED, "aprobado", KitStatus.SUPERSEDED, "sustituido por otro", KitStatus.REJECTED, "rechazado").entrySet()) {
            BrandKit kit = repo.save(new BrandKit(null, "b1", 1, entry.getKey(), content, "j", null, null, NOW, null));
            assertThatThrownBy(() -> service.approve(kit.id())).isInstanceOf(DomainException.class)
                    .hasMessage(BrandKit.NOT_PENDING + " (Este está " + entry.getValue() + ".)");
            assertThatThrownBy(() -> service.reject(kit.id(), "cambia")).isInstanceOf(DomainException.class)
                    .hasMessage(BrandKit.NOT_PENDING + " (Este está " + entry.getValue() + ".)");
        }
    }

    @Test
    void aMissingKitIsNotFound() {
        assertThatThrownBy(() -> service.approve(99)).isInstanceOf(NotFoundException.class).hasMessage("No existe el kit 99.");
        assertThatThrownBy(() -> service.reject(99, "x")).isInstanceOf(NotFoundException.class);
        assertThat(service.find(99)).isEmpty();
    }

    // ------------------------------------------------------------------ reject

    @Test
    void rejectKeepsTheStrippedCommentAndClearsTheApprovalDate() {
        var pend = pending(given(KitFixtures.delito()));
        BrandKit rejected = service.reject(pend.id(), "  más contraste  ");
        assertThat(rejected.status()).isEqualTo(KitStatus.REJECTED);
        assertThat(rejected.comment()).isEqualTo("más contraste");
        assertThat(rejected.approvedAt()).isNull();
    }

    @Test
    void rejectNeedsACommentOfAtMostAThousandCharacters() {
        var pend = pending(given(KitFixtures.delito()));
        assertThatThrownBy(() -> service.reject(pend.id(), "   ")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Escribe qué quieres cambiar para pedir otra versión.");
        assertThatThrownBy(() -> service.reject(pend.id(), "x".repeat(1001))).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El comentario supera los 1000 caracteres.");
        assertThat(service.reject(pend.id(), "x".repeat(1000)).comment()).hasSize(1000);
    }

    // ------------------------------------------------------------------ consultas

    @Test
    void findApprovedAndPendingReadTheRepository() {
        var content = given(KitFixtures.delito());
        var pend = pending(content);
        assertThat(service.find(pend.id())).contains(pend);
        assertThat(service.pending("b1")).contains(pend);
        assertThat(service.approved("b1")).isEmpty();
        service.approve(pend.id());
        assertThat(service.approved("b1")).hasValueSatisfying(k -> assertThat(k.id()).isEqualTo(pend.id()));
        assertThat(service.pending("b1")).isEmpty();
    }

    @Test
    void previewsGiveEachTemplateItsPngInBase64WithTheWarningsAndErrors() {
        var content = given(KitFixtures.delito());
        var kit = pending(content);
        var first = content.templates().getFirst();
        when(previewer.preview(first.svg(), BrandKitService.PREVIEW_WIDTH)).thenReturn(new TemplatePngRender(null, List.of("w"), List.of("e")));
        List<TemplatePreview> previews = service.previews(kit);
        assertThat(previews).hasSize(content.templates().size());
        assertThat(previews.getFirst()).isEqualTo(new TemplatePreview(first.id(), null, List.of("w"), List.of("e")));
        assertThat(previews.get(1).pngBase64()).isEqualTo("AQID");
        assertThat(previews.get(1).templateId()).isEqualTo(content.templates().get(1).id());
    }

    // ------------------------------------------------------------------ openOrderPromotion

    private ProductionAiTasks.Covering covering(ProductionAiTasks.Cover cover) {
        return new ProductionAiTasks.Covering(null, cover, NOW, null);
    }

    @Test
    void theOpenOrderPromotionIsTheFirstOneWithAnOpenKitOrder() {
        String type = AiRequestType.BRAND_KIT.taskType();
        when(promotions.promotionIdsOf("b1")).thenReturn(List.of("p1", "p2", "p3"));
        when(aiTasks.coveringAiTasks(type, "p1")).thenReturn(List.of(covering(ProductionAiTasks.Cover.DONE)));
        when(aiTasks.coveringAiTasks(type, "p2")).thenReturn(List.of(covering(ProductionAiTasks.Cover.DONE), covering(ProductionAiTasks.Cover.OPEN)));
        when(aiTasks.coveringAiTasks(type, "p3")).thenReturn(List.of(covering(ProductionAiTasks.Cover.OPEN)));
        assertThat(service.openOrderPromotion("b1")).contains("p2");
    }

    @Test
    void withoutOpenOrdersThereIsNoPromotion() {
        when(promotions.promotionIdsOf("b1")).thenReturn(List.of("p1"));
        when(aiTasks.coveringAiTasks(AiRequestType.BRAND_KIT.taskType(), "p1")).thenReturn(List.of());
        assertThat(service.openOrderPromotion("b1")).isEmpty();
        when(promotions.promotionIdsOf("b2")).thenReturn(List.of());
        assertThat(service.openOrderPromotion("b2")).isEmpty();
    }
}
