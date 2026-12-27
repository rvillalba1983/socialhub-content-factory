package com.socialhub.promotion.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.platform.NotFoundException;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.promotion.domain.Brand;
import com.socialhub.promotion.domain.BrandIdentity;
import com.socialhub.promotion.domain.BrandSummary;
import com.socialhub.promotion.domain.DecisionRepository;
import com.socialhub.promotion.domain.EditorialDecision;
import com.socialhub.promotion.domain.FolderAssignment;
import com.socialhub.promotion.domain.FolderAssignment.Origin;
import com.socialhub.promotion.domain.FolderRepository;
import com.socialhub.promotion.domain.FolderRole;
import com.socialhub.promotion.domain.IdentityRepository;
import com.socialhub.promotion.domain.Promotion;
import com.socialhub.promotion.domain.PromotionRepository;
import com.socialhub.promotion.domain.PromotionSummary;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Las consultas de marcas y promociones, con los puertos simulados: qué devuelven, en qué orden y cuándo dicen «no existe». */
class PromotionQueriesUnitTest {

    private final PromotionRepository repository = mock(PromotionRepository.class);
    private final FolderRepository folders = mock(FolderRepository.class);
    private final IdentityRepository identities = mock(IdentityRepository.class);
    private final DecisionRepository decisions = mock(DecisionRepository.class);
    private final PromotionQueriesService queries = new PromotionQueriesService(repository, folders, identities, decisions);

    private static final LocalDate D1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate D10 = LocalDate.of(2026, 12, 10);
    private static final LocalDate D20 = LocalDate.of(2026, 12, 20);

    private static Brand brand(String id) { return new Brand(id, "Marca " + id, "@" + id, "#112233", false, List.of("cita", "cierre")); }

    private static Promotion promo(String id, String brandId, String status, LocalDate from, LocalDate to) {
        return promo(id, brandId, status, from, to, List.of());
    }

    private static Promotion promo(String id, String brandId, String status, LocalDate from, LocalDate to, List<Promotion.Resource> resources) {
        return new Promotion(id, brandId, "Promo " + id, "descripción", "alcance", "cadencia", "estilo", from, to, status, "fuente",
                List.of("meta"), List.of("regla propia"), List.of(), List.of(), resources, List.of(), List.of(), List.of(), false);
    }

    private void promotions(Promotion... promotions) {
        when(repository.promotions()).thenReturn(List.of(promotions));
        for (Promotion p : promotions) when(repository.promotion(p.id())).thenReturn(Optional.of(p));
    }

    private void brands(Brand... brands) {
        when(repository.brands()).thenReturn(List.of(brands));
        for (Brand b : brands) when(repository.brand(b.id())).thenReturn(Optional.of(b));
    }

    private void brandFolders(String brandId, Object... pairs) {
        when(folders.brandFolders(brandId)).thenReturn(map(pairs));
    }

    private void promotionFolders(String promotionId, Object... pairs) {
        when(folders.promotionFolders(promotionId)).thenReturn(map(pairs));
    }

    private static Map<FolderRole, String> map(Object... pairs) {
        Map<FolderRole, String> m = new EnumMap<>(FolderRole.class);
        for (int i = 0; i < pairs.length; i += 2) m.put((FolderRole) pairs[i], (String) pairs[i + 1]);
        return m;
    }

    // ------------------------------------------------------------- existencia

    @Test
    void missingBrandsAndPromotionsAre404WithTheirIds() {
        when(repository.brand("x")).thenReturn(Optional.empty());
        when(repository.promotion("y")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> queries.promotion("y")).isInstanceOf(NotFoundException.class).hasMessage("No existe la promoción y");
        assertThatThrownBy(() -> queries.requirePromotion("y")).isInstanceOf(NotFoundException.class).hasMessage("No existe la promoción y");
        assertThatThrownBy(() -> queries.requireBrand("x")).isInstanceOf(NotFoundException.class).hasMessage("No existe la marca x");
        assertThatThrownBy(() -> queries.brandFolders("x")).isInstanceOf(NotFoundException.class).hasMessage("No existe la marca x");
        assertThatThrownBy(() -> queries.identity("x")).isInstanceOf(NotFoundException.class).hasMessage("No existe la marca x");
        assertThatThrownBy(() -> queries.decisions("x")).isInstanceOf(NotFoundException.class).hasMessage("No existe la marca x");
        assertThatThrownBy(() -> queries.identityGaps("x")).isInstanceOf(NotFoundException.class);
    }

    @Test
    void existingOnesPassTheRequirements() {
        brands(brand("b"));
        promotions(promo("p", "b", "ACTIVE", D1, D20));
        queries.requireBrand("b");
        queries.requirePromotion("p");
        assertThat(queries.promotion("p").id()).isEqualTo("p");
        assertThat(queries.brands()).extracting(Brand::id).containsExactly("b");
        assertThat(queries.brandIds()).containsExactly("b");
        assertThat(queries.promotions()).hasSize(1);
        assertThat(queries.brandOf("p")).isEqualTo("b");
        assertThat(queries.promotionIdsOf("b")).containsExactly("p");
        assertThat(queries.promotionIdsOf("otra")).isEmpty();
    }

    // ------------------------------------------------------------- carpetas

    @Test
    void promotionFoldersOverrideTheBrandOnesInRoleOrder() {
        promotions(promo("p", "b", "ACTIVE", D1, D20));
        brandFolders("b", FolderRole.MATERIAL, "/m", FolderRole.REPORTS, "/r-marca", FolderRole.DRAFTS, "/d");
        promotionFolders("p", FolderRole.REPORTS, "/r-promo", FolderRole.ORDERS, "/o");
        assertThat(queries.folders("p")).containsExactly(
                new FolderAssignment(FolderRole.MATERIAL, "/m", Origin.BRAND),
                new FolderAssignment(FolderRole.DRAFTS, "/d", Origin.BRAND),
                new FolderAssignment(FolderRole.REPORTS, "/r-promo", Origin.PROMOTION),
                new FolderAssignment(FolderRole.ORDERS, "/o", Origin.PROMOTION));
        assertThat(queries.folderMap("p")).containsExactly(Map.entry("MATERIAL", "/m"), Map.entry("DRAFTS", "/d"),
                Map.entry("REPORTS", "/r-promo"), Map.entry("ORDERS", "/o"));
        assertThat(queries.reportsFolder("p")).contains("/r-promo");
        assertThat(queries.ordersFolder("p")).contains("/o");
    }

    @Test
    void aRoleWithoutFolderIsAbsent() {
        promotions(promo("p", "b", "ACTIVE", D1, D20));
        brandFolders("b");
        promotionFolders("p");
        assertThat(queries.folders("p")).isEmpty();
        assertThat(queries.reportsFolder("p")).isEmpty();
        assertThat(queries.ordersFolder("p")).isEmpty();
    }

    @Test
    void brandFoldersAreListedAsBrandOnes() {
        brands(brand("b"));
        brandFolders("b", FolderRole.MATERIAL, "/m", FolderRole.GENERATED, "/g", FolderRole.ORDERS, "/o");
        assertThat(queries.brandFolders("b")).containsExactly(
                new FolderAssignment(FolderRole.MATERIAL, "/m", Origin.BRAND),
                new FolderAssignment(FolderRole.GENERATED, "/g", Origin.BRAND),
                new FolderAssignment(FolderRole.ORDERS, "/o", Origin.BRAND));
        assertThat(queries.brandMaterialFolder("b")).contains("/m");
        assertThat(queries.brandGeneratedFolder("b")).contains("/g");
        assertThat(queries.brandOrdersFolder("b")).contains("/o");
        assertThat(queries.brandMaterialFolder("otra")).isEmpty();
    }

    @Test
    void aBrandNeedsAFolderForEveryRole() {
        Object[] all = new Object[FolderRole.values().length * 2];
        for (int i = 0; i < FolderRole.values().length; i++) {
            all[2 * i] = FolderRole.values()[i];
            all[2 * i + 1] = "/" + i;
        }
        brandFolders("completa", all);
        assertThat(queries.hasAllBrandFolders("completa")).isTrue();
        brandFolders("falta", FolderRole.MATERIAL, "/m");
        assertThat(queries.hasAllBrandFolders("falta")).isFalse();
        brandFolders("vacia");
        assertThat(queries.hasAllBrandFolders("vacia")).isFalse();
    }

    @Test
    void driveFoldersAreTheDriveResourcesThenTheRoleFoldersWithoutRepeats() {
        promotions(promo("p", "b", "ACTIVE", D1, D20, List.of(
                new Promotion.Resource("DRIVE", "/drive/a", ""), new Promotion.Resource("WEB", "https://x", ""),
                new Promotion.Resource("DRIVE", "/drive/a", ""), new Promotion.Resource("DRIVE", "/drive/b", ""))));
        brandFolders("b", FolderRole.MATERIAL, "/drive/b", FolderRole.GENERATED, "/g");
        promotionFolders("p");
        assertThat(queries.driveFolders("p")).containsExactly("/drive/a", "/drive/b", "/g");
        assertThat(queries.materialFolders("p")).containsExactly("/drive/a", "/drive/b");
    }

    @Test
    void theMaterialFolderOfTheBrandIsAddedAfterTheDriveResources() {
        promotions(promo("p", "b", "ACTIVE", D1, D20, List.of(new Promotion.Resource("DRIVE", "/drive/a", ""))));
        brandFolders("b", FolderRole.MATERIAL, "/material");
        promotionFolders("p");
        assertThat(queries.materialFolders("p")).containsExactly("/drive/a", "/material");
    }

    @Test
    void allFoldersMergeBrandsAndPromotionsWithoutRepeats() {
        brands(brand("b1"), brand("b2"));
        promotions(promo("p", "b1", "ACTIVE", D1, D20, List.of(new Promotion.Resource("DRIVE", "/r", ""))));
        brandFolders("b1", FolderRole.MATERIAL, "/m");
        brandFolders("b2", FolderRole.MATERIAL, "/m", FolderRole.GENERATED, "/g2");
        promotionFolders("p", FolderRole.REPORTS, "/inf");
        assertThat(queries.allFolders()).containsExactly("/m", "/g2", "/r", "/inf");
    }

    // ------------------------------------------------------------- fechas y estados

    @Test
    void activeBetweenKeepsActiveOnesThatOverlapTheIntervalInclusively() {
        promotions(promo("activa", "b", "ACTIVE", D1, D10), promo("planificada", "b", "PLANNED", D1, D10),
                promo("pausada", "b", "PAUSED", D1, D10), promo("antes", "b", "ACTIVE", D1, D10.minusDays(1)),
                promo("despues", "b", "ACTIVE", D10.plusDays(1), D20));
        assertThat(queries.activeBetween(D10, D10)).containsExactly("activa");
        assertThat(queries.activeBetween(D10.plusDays(1), D10.plusDays(1))).containsExactly("despues");
        assertThat(queries.activeBetween(D1.minusDays(5), D1.minusDays(1))).isEmpty();
    }

    @Test
    void proposableBetweenAlsoKeepsPlannedButNotPausedOrFinished() {
        promotions(promo("activa", "b", "ACTIVE", D1, D10), promo("planificada", "b", "PLANNED", D1, D10),
                promo("pausada", "b", "PAUSED", D1, D10), promo("terminada", "b", "FINISHED", D1, D10),
                promo("lejos", "b", "PLANNED", D20, D20));
        assertThat(queries.proposableBetween(D1, D10)).containsExactly("activa", "planificada");
        assertThat(queries.proposableBetween(D10, D20)).containsExactly("activa", "planificada", "lejos");
        assertThat(queries.proposableBetween(D10.plusDays(1), D20.minusDays(1))).isEmpty();
    }

    @Test
    void proposableDatesListActiveAndPlannedWithTheirDates() {
        promotions(promo("a", "b", "ACTIVE", D1, D10), promo("p", "b", "PLANNED", D10, D20), promo("x", "b", "PAUSED", D1, D20));
        assertThat(queries.proposableDates()).containsExactly(new PromotionQueries.PromotionDates("a", D1, D10),
                new PromotionQueries.PromotionDates("p", D10, D20));
    }

    @Test
    void datesCadenceAndStyleComeFromThePromotion() {
        promotions(promo("p", "b", "ACTIVE", D1, D20));
        assertThat(queries.datesOf("p")).isEqualTo(new PromotionQueries.Dates(D1, D20));
        assertThat(queries.cadenceOf("p")).isEqualTo("cadencia");
        assertThat(queries.cadenceOf("otra")).isNull();
        when(repository.promotion("otra")).thenReturn(Optional.empty());
        assertThat(queries.cadenceOf("otra")).isNull();
        assertThat(queries.visualStyleOf("p")).isEqualTo("estilo");
    }

    @Test
    void rulesAreThePromotionsOwnThenTheCommonOnes() {
        promotions(promo("p", "b", "ACTIVE", D1, D20));
        when(repository.commonRules()).thenReturn(List.of("común 1", "común 2"));
        assertThat(queries.commonRules()).containsExactly("común 1", "común 2");
        assertThat(queries.rulesFor("p")).containsExactly("regla propia", "común 1", "común 2");
    }

    // ------------------------------------------------------------- marca

    @Test
    void brandAttributesAreEmptyWhenTheBrandDoesNotExist() {
        brands(brand("b"));
        when(repository.brand("x")).thenReturn(Optional.empty());
        assertThat(queries.colorOf("b")).isEqualTo("#112233");
        assertThat(queries.handleOf("b")).isEqualTo("@b");
        assertThat(queries.kitPiecesOf("b")).containsExactly("cita", "cierre");
        assertThat(queries.colorOf("x")).isEmpty();
        assertThat(queries.handleOf("x")).isEmpty();
        assertThat(queries.kitPiecesOf("x")).isEmpty();
    }

    @Test
    void brandsWithoutAValidColorAreListed() {
        brands(brand("con"), new Brand("sin", "Sin color", "@s", "", false), new Brand("mal", "Mal", "@m", "rojo", false));
        assertThat(queries.brandsWithoutColor()).containsExactly(new PromotionQueries.BrandRef("sin", "Sin color"),
                new PromotionQueries.BrandRef("mal", "Mal"));
    }

    @Test
    void summariesBecomeReferences() {
        when(repository.brandSummaries()).thenReturn(List.of(new BrandSummary("b", "Marca B")));
        when(repository.promotionSummaries()).thenReturn(List.of(new PromotionSummary("p", "b", "Promo", "ACTIVE", D1, D20)));
        assertThat(queries.brandRefs()).containsExactly(new PromotionQueries.BrandRef("b", "Marca B"));
        assertThat(queries.promotionRefs()).containsExactly(new PromotionQueries.PromotionRef("p", "b", "Promo", "ACTIVE", D1, D20));
    }

    // ------------------------------------------------------------- identidad y decisiones

    @Test
    void identityIsEmptyWhenNotFilledAndAiViewsUseIt() {
        brands(brand("b"));
        promotions(promo("p", "b", "ACTIVE", D1, D20));
        when(identities.identity("b")).thenReturn(Optional.empty());
        assertThat(queries.identity("b")).isEqualTo(BrandIdentity.EMPTY);
        assertThat(queries.identityGaps("b")).containsExactly("el tono", "el público");
        assertThat(queries.identityForAi("p")).isEmpty();
        assertThat(queries.qualityRulesOf("p")).isEqualTo(new PromotionQueries.QualityRules(List.of(), "", ""));
    }

    @Test
    void qualityRulesAndAiIdentityComeFromTheBrandOfThePromotion() {
        brands(brand("b"));
        promotions(promo("p", "b", "ACTIVE", D1, D20));
        BrandIdentity identity = new BrandIdentity("Cercano", "Lectores", List.of(), List.of(), List.of("barato", "ya"), List.of(),
                "", "", "", "", "Compra ya", "#libro");
        when(identities.identity("b")).thenReturn(Optional.of(identity));
        assertThat(queries.identity("b")).isEqualTo(identity);
        assertThat(queries.identityGaps("b")).isEmpty();
        assertThat(queries.identityForAi("p")).containsEntry("tone", "Cercano").containsEntry("call_to_action", "Compra ya");
        assertThat(queries.qualityRulesOf("p")).isEqualTo(new PromotionQueries.QualityRules(List.of("barato", "ya"), "Compra ya", "#libro"));
    }

    @Test
    void decisionsAreListedAndReferencedByIdTextAndDate() {
        brands(brand("b"));
        Instant at = Instant.parse("2026-12-04T10:00:00Z");
        when(decisions.decisions("b")).thenReturn(List.of(new EditorialDecision(7, "No hablar de precios", at)));
        assertThat(queries.decisions("b")).containsExactly(new EditorialDecision(7, "No hablar de precios", at));
        assertThat(queries.decisionRefs("b")).containsExactly(new PromotionQueries.DecisionRef(7, "No hablar de precios", at));
    }

    // ------------------------------------------------------------- resumen para Claude

    @Test
    void theAiSummaryOnlyIncludesFilledFields() {
        Promotion full = new Promotion("p", "b", "Promo p", "descripción", "alcance", "cadencia", "estilo", D1, D20, "ACTIVE", "fuente",
                List.of("meta"), List.of(), List.of(),
                List.of(new Promotion.Milestone(D1, D10, "Lanzamiento"), new Promotion.Milestone(D10, null, "Cierre")),
                List.of(), List.of(), List.of(), List.of(), false);
        Promotion bare = new Promotion("q", "b", "Promo q", "", "", "", "", D1, D20, "ACTIVE", "", List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(), false);
        promotions(full, bare);
        assertThat(queries.summaryForAi("p")).containsExactly(Map.entry("name", "Promo p"), Map.entry("description", "descripción"),
                Map.entry("scope", "alcance"), Map.entry("cadence", "cadencia"), Map.entry("dates", D1 + " – " + D20),
                Map.entry("goals", List.of("meta")),
                Map.entry("milestones", List.of(D1 + " – " + D10 + ": Lanzamiento", D10 + ": Cierre")));
        assertThat(queries.summaryForAi("q")).containsExactly(Map.entry("name", "Promo q"), Map.entry("dates", D1 + " – " + D20));
    }
}
