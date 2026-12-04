package com.socialhub.promotion.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.platform.AppModeHolder;
import com.socialhub.platform.DomainException;
import com.socialhub.platform.NotFoundException;
import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.promotion.domain.Brand;
import com.socialhub.promotion.domain.BrandDraft;
import com.socialhub.promotion.domain.BrandIdentity;
import com.socialhub.promotion.domain.DecisionRepository;
import com.socialhub.promotion.domain.EditorialDecision;
import com.socialhub.promotion.domain.FolderAssignment;
import com.socialhub.promotion.domain.FolderMaker;
import com.socialhub.promotion.domain.FolderRepository;
import com.socialhub.promotion.domain.FolderRole;
import com.socialhub.promotion.domain.IdentityRepository;
import com.socialhub.promotion.domain.Promotion;
import com.socialhub.promotion.domain.PromotionDraft;
import com.socialhub.promotion.domain.PromotionRepository;
import com.socialhub.promotion.domain.PublicShareMemo;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/**
 * El alta y la edición de marcas y promociones, sus carpetas, la identidad y las decisiones editoriales. Sin Spring ni
 * base de datos: réplicas en memoria de los puertos, que guardan lo que se les da igual que los adaptadores de verdad.
 */
class PromotionServiceUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-04T10:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    /** Una ruta absoluta en cualquier sistema (en Windows lleva su unidad). */
    private static final Path BASE = Path.of(System.getProperty("java.io.tmpdir")).toAbsolutePath().resolve("socialhub-prueba");

    // ------------------------------------------------------------------ Réplicas

    static final class Repo implements PromotionRepository {
        final Map<String, Brand> brands = new LinkedHashMap<>();
        final Map<String, Promotion> promotions = new LinkedHashMap<>();
        int saves;

        @Override public List<Brand> brands() { throw new UnsupportedOperationException(); }
        @Override public List<Promotion> promotions() { return List.copyOf(promotions.values()); }
        @Override public List<com.socialhub.promotion.domain.BrandSummary> brandSummaries() { throw new UnsupportedOperationException(); }
        @Override public List<com.socialhub.promotion.domain.PromotionSummary> promotionSummaries() { throw new UnsupportedOperationException(); }
        @Override public Optional<Promotion> promotion(String id) { return Optional.ofNullable(promotions.get(id)); }
        @Override public Optional<Brand> brand(String id) { return Optional.ofNullable(brands.get(id)); }
        @Override public List<String> commonRules() { throw new UnsupportedOperationException(); }
        @Override public boolean brandIdTaken(String id) { return brands.containsKey(id); }
        @Override public boolean promotionIdTaken(String id) { return promotions.containsKey(id); }

        @Override
        public Brand save(Brand brand) {
            brands.put(brand.id(), brand);
            saves++;
            return brand;
        }

        @Override
        public Promotion save(Promotion promotion) {
            promotions.put(promotion.id(), promotion);
            saves++;
            return promotion;
        }
    }

    static final class Folders implements FolderRepository {
        final Map<String, Map<FolderRole, String>> brand = new HashMap<>();
        final Map<String, Map<FolderRole, String>> promotion = new HashMap<>();
        int replaced;

        @Override public Map<FolderRole, String> brandFolders(String brandId) { return new EnumMap<>(roles(brand.get(brandId))); }
        @Override public Map<FolderRole, String> promotionFolders(String promotionId) { return new EnumMap<>(roles(promotion.get(promotionId))); }

        @Override
        public void replaceBrandFolders(String brandId, Map<FolderRole, String> folders) {
            brand.put(brandId, new EnumMap<>(roles(folders)));
            replaced++;
        }

        @Override
        public void replacePromotionFolders(String promotionId, Map<FolderRole, String> folders) {
            promotion.put(promotionId, new EnumMap<>(roles(folders)));
            replaced++;
        }

        private static Map<FolderRole, String> roles(Map<FolderRole, String> map) {
            return map == null || map.isEmpty() ? new EnumMap<>(FolderRole.class) : map;
        }
    }

    static final class Identities implements IdentityRepository {
        final Map<String, BrandIdentity> byBrand = new HashMap<>();
        int saves;

        @Override public Optional<BrandIdentity> identity(String brandId) { return Optional.ofNullable(byBrand.get(brandId)); }

        @Override
        public void save(String brandId, BrandIdentity identity) {
            byBrand.put(brandId, identity);
            saves++;
        }
    }

    static final class Decisions implements DecisionRepository {
        record Stored(String brandId, EditorialDecision decision) {}

        final List<Stored> all = new ArrayList<>();
        long next = 1;

        @Override
        public List<EditorialDecision> decisions(String brandId) {
            return all.stream().filter(s -> s.brandId().equals(brandId)).map(Stored::decision).toList();
        }

        @Override
        public EditorialDecision add(String brandId, String text, Instant at) {
            EditorialDecision decision = new EditorialDecision(next++, text, at);
            all.add(new Stored(brandId, decision));
            return decision;
        }

        @Override
        public boolean delete(String brandId, long id) {
            return all.removeIf(s -> s.brandId().equals(brandId) && s.decision().id() == id);
        }
    }

    static final class Maker implements FolderMaker {
        final List<String> ensured = new ArrayList<>();
        final List<String> reachableAsked = new ArrayList<>();
        final Map<String, String> failing = new HashMap<>();
        boolean reachable = true;

        @Override
        public boolean ensure(String location) {
            ensured.add(location);
            if (failing.containsKey(location)) throw new IllegalStateException(failing.get(location));
            return true;
        }

        @Override
        public boolean reachable(String location) {
            reachableAsked.add(location);
            return reachable;
        }
    }

    static final class Share implements PublicShareMemo {
        final Map<String, String> marked = new HashMap<>();

        @Override public Optional<String> markedFor(String brandId) { return Optional.ofNullable(marked.get(brandId)); }
        @Override public void mark(String brandId, String ordersFolder) { marked.put(brandId, ordersFolder); }
        @Override public void clear(String brandId) { marked.remove(brandId); }
    }

    private final Repo repo = new Repo();
    private final Folders folders = new Folders();
    private final Identities identities = new Identities();
    private final Decisions decisions = new Decisions();
    private final Maker maker = new Maker();
    private final Share share = new Share();
    private final List<Object> events = new ArrayList<>();
    private final AppModeHolder mode = mock(AppModeHolder.class);
    private final PromotionQueries queries = mock(PromotionQueries.class);
    private final ApplicationEventPublisher publisher = events::add;
    private final PromotionService service = new PromotionService(repo, mode, publisher, folders, queries, identities, decisions,
            Clock.fixed(NOW, ZoneOffset.UTC), maker, share);

    PromotionServiceUnitTest() {
        // Las consultas leen lo que haya guardado en el momento de preguntar: así se comprueba el orden
        when(queries.brandFolders(anyString())).thenAnswer(i -> assignments(folders.brandFolders(i.getArgument(0)), FolderAssignment.Origin.BRAND));
        when(queries.folders(anyString())).thenAnswer(i -> assignments(folders.promotionFolders(i.getArgument(0)), FolderAssignment.Origin.PROMOTION));
        when(queries.identity(anyString())).thenAnswer(i -> identities.identity(i.getArgument(0)).orElse(BrandIdentity.EMPTY));
    }

    // ------------------------------------------------------------------ Apoyo

    private static List<FolderAssignment> assignments(Map<FolderRole, String> map, FolderAssignment.Origin origin) {
        return map.entrySet().stream().map(e -> new FolderAssignment(e.getKey(), e.getValue(), origin)).toList();
    }

    private static String abs(String name) { return BASE.resolve(name).toString(); }

    private void demoMode(boolean demo) { when(mode.isDemo()).thenReturn(demo); }

    private Brand brand(String id, boolean demo) {
        Brand brand = new Brand(id, "Marca " + id, "@" + id, "#112233", demo, List.of("cita", "cierre"));
        repo.brands.put(id, brand);
        return brand;
    }

    private static Promotion promotion(String id, String status, LocalDate start, LocalDate end, boolean demo) {
        return new Promotion(id, "b", "Promo " + id, "descripción", "alcance", "cadencia", "estilo", start, end, status, "fuente",
                List.of("meta"), List.of("regla"), List.of("tarea"), List.of(new Promotion.Milestone(start, null, "hito")),
                List.of(new Promotion.Resource("tipo", "sitio", "detalle")), List.of(new Promotion.Automation("a", "s", "m", "r", "e")),
                List.of(new Promotion.Route("n", "e", "l", "notas")), List.of(new Promotion.Setting("l", "v", "o")), demo);
    }

    private Promotion promotion(String id, String status, LocalDate start, LocalDate end) {
        Promotion promotion = promotion(id, status, start, end, false);
        repo.promotions.put(id, promotion);
        return promotion;
    }

    private static PromotionDraft draft(String brandId, String name, LocalDate start, LocalDate end) {
        return new PromotionDraft(brandId, name, "  una descripción  ", null, "  semanal ", null, start, end, "PLANNED", null,
                List.of("meta"), null, null, null, null, null, null, null);
    }

    private static BrandDraft brandDraft(String color) { return new BrandDraft("  Mi marca  ", "  @mimarca ", color); }

    // ------------------------------------------------------------------ Marcas

    @Test
    void aNewBrandGetsAnIdFromItsNameCleanFieldsAndTheScreenIsTold() {
        demoMode(false);

        Brand created = service.createBrand(brandDraft("#a1B2c3"));

        assertThat(created).isEqualTo(new Brand("mi-marca", "Mi marca", "@mimarca", "#a1B2c3", false));
        assertThat(repo.brands).containsEntry("mi-marca", created);
        assertThat(created.kitPieces()).containsExactly("cierre", "historia");
        assertThat(events).containsExactly(new FactoryChanged("brand", "mi-marca"));
    }

    @Test
    void aBrandCreatedInDemoModeIsMarkedAsAnExample() {
        demoMode(true);

        assertThat(service.createBrand(brandDraft("#000000")).demo()).isTrue();
        demoMode(false);
        assertThat(service.createBrand(new BrandDraft("Otra", "@otra", "#000000")).demo()).isFalse();
    }

    @Test
    void twoBrandsWithTheSameNameGetDifferentIds() {
        demoMode(false);

        service.createBrand(brandDraft("#000000"));
        service.createBrand(brandDraft("#000000"));
        service.createBrand(brandDraft("#000000"));

        assertThat(repo.brands.keySet()).containsExactly("mi-marca", "mi-marca-2", "mi-marca-3");
    }

    @Test
    void aBrandWithoutAValidColorIsRejectedAndNothingIsSavedOrAnnounced() {
        demoMode(false);
        for (String color : new String[] {null, "", "rojo", "#12345", "#1234567", "112233", "#GGGGGG", " #112233"}) {
            assertThatThrownBy(() -> service.createBrand(brandDraft(color))).as("color %s", color)
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("color de la marca");
        }
        brand("b", false);
        assertThatThrownBy(() -> service.updateBrand("b", brandDraft("rojo"))).isInstanceOf(IllegalArgumentException.class);

        assertThat(repo.saves).isZero();
        assertThat(events).isEmpty();
    }

    @Test
    void editingABrandKeepsItsIdItsExampleMarkAndItsKitPieces() {
        demoMode(false);
        brand("b", true);

        Brand updated = service.updateBrand("b", new BrandDraft("  Nuevo nombre ", " @nuevo  ", "#ffffff"));

        assertThat(updated).isEqualTo(new Brand("b", "Nuevo nombre", "@nuevo", "#ffffff", true, List.of("cita", "cierre")));
        assertThat(repo.brands.get("b")).isEqualTo(updated);
        assertThat(events).containsExactly(new FactoryChanged("brand", "b"));
    }

    @Test
    void editingAnUnknownBrandIsNotFoundButAnInvalidColorIsReportedFirst() {
        assertThatThrownBy(() -> service.updateBrand("nadie", brandDraft("#000000"))).isInstanceOf(NotFoundException.class)
                .hasMessage("No existe la marca nadie");
        assertThatThrownBy(() -> service.updateBrand("nadie", brandDraft("rojo"))).isInstanceOf(IllegalArgumentException.class);

        assertThat(repo.saves).isZero();
        assertThat(events).isEmpty();
    }

    // ------------------------------------------------------------------ Promociones

    @Test
    void aNewPromotionGetsAnIdItsFieldsCleanAndTheExampleMarkOfTheCurrentMode() {
        demoMode(true);
        brand("b", false);

        Promotion created = service.createPromotion(draft("b", "Lanzamiento del poemario", TODAY, TODAY.plusDays(30)));

        assertThat(created.id()).isEqualTo("lanzamiento-del-poemario");
        assertThat(created.brandId()).isEqualTo("b");
        assertThat(created.description()).isEqualTo("una descripción");
        assertThat(created.scope()).isEmpty();
        assertThat(created.cadence()).isEqualTo("semanal");
        assertThat(created.goals()).containsExactly("meta");
        assertThat(created.rules()).isEmpty();
        assertThat(created.startsOn()).isEqualTo(TODAY);
        assertThat(created.endsOn()).isEqualTo(TODAY.plusDays(30));
        assertThat(created.status()).isEqualTo("PLANNED");
        assertThat(created.demo()).isTrue();
        assertThat(repo.promotions).containsEntry("lanzamiento-del-poemario", created);
        assertThat(events).containsExactly(new FactoryChanged("promotion", "lanzamiento-del-poemario"));

        demoMode(false);
        assertThat(service.createPromotion(draft("b", "Otra", TODAY, TODAY)).demo()).isFalse();
    }

    @Test
    void twoPromotionsWithTheSameNameGetDifferentIds() {
        demoMode(false);
        brand("b", false);

        service.createPromotion(draft("b", "Campaña", TODAY, TODAY));
        service.createPromotion(draft("b", "Campaña", TODAY, TODAY));

        assertThat(repo.promotions.keySet()).containsExactly("campana", "campana-2");
    }

    @Test
    void aPromotionNeedsAnExistingBrandAndCannotEndBeforeItStarts() {
        demoMode(false);
        brand("b", false);

        assertThatThrownBy(() -> service.createPromotion(draft("nadie", "X", TODAY, TODAY)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("No existe la marca nadie");
        assertThatThrownBy(() -> service.createPromotion(draft("b", "X", TODAY, TODAY.minusDays(1))))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("La promoción no puede terminar antes de empezar");
        // Con las dos cosas mal se avisa primero de la marca
        assertThatThrownBy(() -> service.createPromotion(draft("nadie", "X", TODAY, TODAY.minusDays(1)))).hasMessage("No existe la marca nadie");

        assertThat(repo.saves).isZero();
        assertThat(events).isEmpty();
        // Terminar el mismo día que empieza es válido
        assertThat(service.createPromotion(draft("b", "X", TODAY, TODAY)).endsOn()).isEqualTo(TODAY);
    }

    @Test
    void editingAPromotionKeepsItsIdAndItsExampleMark() {
        demoMode(false);
        brand("b", false);
        repo.promotions.put("p1", promotion("p1", "ACTIVE", TODAY, TODAY.plusDays(5), true));

        Promotion updated = service.updatePromotion("p1", draft("b", "Nombre nuevo", TODAY, TODAY.plusDays(9)));

        assertThat(updated.id()).isEqualTo("p1");
        assertThat(updated.name()).isEqualTo("Nombre nuevo");
        assertThat(updated.endsOn()).isEqualTo(TODAY.plusDays(9));
        assertThat(updated.demo()).isTrue();
        assertThat(repo.promotions.get("p1")).isEqualTo(updated);
        assertThat(events).containsExactly(new FactoryChanged("promotion", "p1"));

        demoMode(true);
        repo.promotions.put("p1", promotion("p1", "ACTIVE", TODAY, TODAY, false));
        assertThat(service.updatePromotion("p1", draft("b", "Otra vez", TODAY, TODAY)).demo()).isFalse();
    }

    @Test
    void editingAnUnknownPromotionIsNotFoundBeforeAnythingElseIsChecked() {
        brand("b", false);

        assertThatThrownBy(() -> service.updatePromotion("nada", draft("nadie", "X", TODAY, TODAY.minusDays(1))))
                .isInstanceOf(NotFoundException.class).hasMessage("No existe la promoción nada");

        promotion("p1", "PLANNED", TODAY, TODAY);
        assertThatThrownBy(() -> service.updatePromotion("p1", draft("nadie", "X", TODAY, TODAY)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("No existe la marca nadie");
        assertThatThrownBy(() -> service.updatePromotion("p1", draft("b", "X", TODAY, TODAY.minusDays(1))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(repo.saves).isZero();
        assertThat(events).isEmpty();
    }

    @Test
    void plannedPromotionsThatHaveAlreadyStartedAndNotEndedBecomeActive() {
        Promotion startsToday = promotion("starts-today", "PLANNED", TODAY, TODAY.plusDays(10));
        Promotion started = promotion("started", "PLANNED", TODAY.minusDays(5), TODAY.plusDays(5));
        Promotion endsToday = promotion("ends-today", "PLANNED", TODAY.minusDays(10), TODAY);
        Promotion future = promotion("future", "PLANNED", TODAY.plusDays(1), TODAY.plusDays(9));
        Promotion over = promotion("over", "PLANNED", TODAY.minusDays(9), TODAY.minusDays(1));
        Promotion active = promotion("active", "ACTIVE", TODAY.minusDays(5), TODAY.plusDays(5));
        Promotion done = promotion("done", "COMPLETED", TODAY.minusDays(5), TODAY.plusDays(5));

        List<String> activated = service.activateStarted(TODAY);

        assertThat(activated).containsExactly("starts-today", "started", "ends-today");
        assertThat(repo.promotions.get("starts-today")).isEqualTo(withStatus(startsToday, "ACTIVE"));
        assertThat(repo.promotions.get("started")).isEqualTo(withStatus(started, "ACTIVE"));
        assertThat(repo.promotions.get("ends-today")).isEqualTo(withStatus(endsToday, "ACTIVE"));
        assertThat(repo.promotions.get("future")).isEqualTo(future);
        assertThat(repo.promotions.get("over")).isEqualTo(over);
        assertThat(repo.promotions.get("active")).isEqualTo(active);
        assertThat(repo.promotions.get("done")).isEqualTo(done);
        assertThat(repo.saves).isEqualTo(3);
        assertThat(events).containsExactly(new FactoryChanged("promotion", "starts-today"), new FactoryChanged("promotion", "started"),
                new FactoryChanged("promotion", "ends-today"));
    }

    @Test
    void whenNothingHasToStartNothingIsSavedAndNothingIsAnnounced() {
        promotion("future", "PLANNED", TODAY.plusDays(1), TODAY.plusDays(9));

        assertThat(service.activateStarted(TODAY)).isEmpty();
        assertThat(repo.saves).isZero();
        assertThat(events).isEmpty();
    }

    private static Promotion withStatus(Promotion p, String status) {
        return new Promotion(p.id(), p.brandId(), p.name(), p.description(), p.scope(), p.cadence(), p.visualStyle(), p.startsOn(),
                p.endsOn(), status, p.metricsSource(), p.goals(), p.rules(), p.humanTodos(), p.milestones(), p.resources(),
                p.automations(), p.routes(), p.settings(), p.demo());
    }

    // ------------------------------------------------------------------ Carpetas: papeles

    @Test
    void theRolesOfABrandAreReplacedWithCleanFullPathsAndTheNewOnesAreReturned() {
        brand("b", false);
        folders.brand.put("b", new EnumMap<>(Map.of(FolderRole.REPORTS, abs("viejo"))));
        Map<FolderRole, String> given = new HashMap<>();
        given.put(FolderRole.MATERIAL, "  " + abs("material") + "  ");
        given.put(FolderRole.DRAFTS, abs("borradores"));
        given.put(FolderRole.GENERATED, "   ");
        given.put(FolderRole.APPROVED, "");
        given.put(FolderRole.PUBLISHED, null);

        List<FolderAssignment> result = service.replaceBrandFolders("b", given);

        assertThat(folders.brand.get("b")).containsOnly(Map.entry(FolderRole.MATERIAL, abs("material")), Map.entry(FolderRole.DRAFTS, abs("borradores")));
        assertThat(result).containsExactly(new FolderAssignment(FolderRole.MATERIAL, abs("material"), FolderAssignment.Origin.BRAND),
                new FolderAssignment(FolderRole.DRAFTS, abs("borradores"), FolderAssignment.Origin.BRAND));
        assertThat(events).containsExactly(new FactoryChanged("brand", "b"));
    }

    @Test
    void aRelativeOrInvalidPathIsRejectedAndNothingIsReplaced() {
        brand("b", false);
        promotion("p1", "PLANNED", TODAY, TODAY);

        assertThatThrownBy(() -> service.replaceBrandFolders("b", Map.of(FolderRole.DRAFTS, "relativa/carpeta")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("La carpeta de «Borradores» debe ser una ruta completa: relativa/carpeta");
        assertThatThrownBy(() -> service.replaceBrandFolders("b", Map.of(FolderRole.MATERIAL, "a\0b")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Ruta no válida para «Material»: a\0b");
        assertThatThrownBy(() -> service.replacePromotionFolders("p1", Map.of(FolderRole.ORDERS, "otra/relativa")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("«Encargos»");

        assertThat(folders.replaced).isZero();
        assertThat(events).isEmpty();
    }

    @Test
    void theRolesOfAnUnknownBrandOrPromotionAreNotFound() {
        assertThatThrownBy(() -> service.replaceBrandFolders("nadie", Map.of())).isInstanceOf(NotFoundException.class)
                .hasMessage("No existe la marca nadie");
        assertThatThrownBy(() -> service.replacePromotionFolders("nada", Map.of())).isInstanceOf(NotFoundException.class)
                .hasMessage("No existe la promoción nada");

        assertThat(folders.replaced).isZero();
        assertThat(events).isEmpty();
    }

    @Test
    void thePromotionExceptionsAreReplacedAndTheOnesInForceAreReturned() {
        promotion("p1", "PLANNED", TODAY, TODAY);

        List<FolderAssignment> result = service.replacePromotionFolders("p1", Map.of(FolderRole.DRAFTS, " " + abs("propia") + " "));

        assertThat(folders.promotion.get("p1")).containsOnly(Map.entry(FolderRole.DRAFTS, abs("propia")));
        assertThat(result).containsExactly(new FolderAssignment(FolderRole.DRAFTS, abs("propia"), FolderAssignment.Origin.PROMOTION));
        assertThat(events).containsExactly(new FactoryChanged("promotion", "p1"));
    }

    // ------------------------------------------------------------------ Carpetas: crearlas

    @Test
    void withARootTheBrandFoldersAndTheOrderSubfoldersAreCreatedAndTheSevenRolesPointThere() {
        brand("b", false);
        String root = abs("raiz");

        List<FolderAssignment> result = service.createBrandFolders("b", "  " + root + "  ");

        Path orders = BASE.resolve("raiz").resolve("encargos");
        assertThat(maker.reachableAsked).containsExactly(root);
        assertThat(maker.ensured).containsExactly(root, abs("raiz/borradores"), abs("raiz/generados"), abs("raiz/aprobados"),
                abs("raiz/publicados"), abs("raiz/informes"), orders.toString(), orders.resolve("para-claude").toString(),
                orders.resolve("para-claude-pc").toString(), orders.resolve("de-claude").toString(), orders.resolve("publico").toString());
        assertThat(folders.brand.get("b")).containsOnly(Map.entry(FolderRole.MATERIAL, root), Map.entry(FolderRole.DRAFTS, abs("raiz/borradores")),
                Map.entry(FolderRole.GENERATED, abs("raiz/generados")), Map.entry(FolderRole.APPROVED, abs("raiz/aprobados")),
                Map.entry(FolderRole.PUBLISHED, abs("raiz/publicados")), Map.entry(FolderRole.REPORTS, abs("raiz/informes")),
                Map.entry(FolderRole.ORDERS, orders.toString()));
        assertThat(result).hasSize(7).allSatisfy(a -> assertThat(a.origin()).isEqualTo(FolderAssignment.Origin.BRAND));
        assertThat(events).containsExactly(new FactoryChanged("brand", "b"));
    }

    @Test
    void withARootThatCannotBeReachedNothingIsCreatedOrSaved() {
        brand("b", false);
        maker.reachable = false;
        String root = abs("raiz");

        assertThatThrownBy(() -> service.createBrandFolders("b", root)).isInstanceOf(DomainException.class)
                .hasMessage("No se puede acceder a la carpeta raíz «" + root + "». ¿Está la unidad disponible y Google Drive para ordenador abierto?");

        assertThat(maker.ensured).isEmpty();
        assertThat(folders.replaced).isZero();
        assertThat(events).isEmpty();
    }

    @Test
    void aRelativeRootIsRejectedBeforeAskingTheDisk() {
        brand("b", false);

        assertThatThrownBy(() -> service.createBrandFolders("b", "carpeta/relativa")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("«Material»");

        assertThat(maker.reachableAsked).isEmpty();
        assertThat(maker.ensured).isEmpty();
    }

    @Test
    void withoutARootOnlyTheFoldersAlreadyAssignedAreCreatedAndNoSubfoldersEvenForOrders() {
        brand("b", false);
        folders.brand.put("b", new EnumMap<>(Map.of(FolderRole.DRAFTS, abs("a/borradores"), FolderRole.ORDERS, abs("a/encargos"))));

        service.createBrandFolders("b", null);
        assertThat(maker.ensured).containsExactly(abs("a/borradores"), abs("a/encargos"));

        maker.ensured.clear();
        service.createBrandFolders("b", "   ");
        assertThat(maker.ensured).containsExactly(abs("a/borradores"), abs("a/encargos"));
        assertThat(maker.reachableAsked).isEmpty();
        assertThat(folders.brand.get("b")).containsOnly(Map.entry(FolderRole.DRAFTS, abs("a/borradores")), Map.entry(FolderRole.ORDERS, abs("a/encargos")));
        assertThat(events).hasSize(2);
    }

    @Test
    void withoutARootOrAssignedFoldersThereIsNothingToCreate() {
        brand("b", false);

        assertThatThrownBy(() -> service.createBrandFolders("b", null)).isInstanceOf(DomainException.class)
                .hasMessage("Escribe una carpeta raíz o la ruta de cada papel antes de crear las carpetas.");
        assertThatThrownBy(() -> service.createBrandFolders("b", "")).isInstanceOf(DomainException.class);

        assertThat(maker.ensured).isEmpty();
        assertThat(folders.replaced).isZero();
        assertThat(events).isEmpty();
    }

    @Test
    void creatingTheFoldersOfAnUnknownBrandIsNotFound() {
        assertThatThrownBy(() -> service.createBrandFolders("nadie", abs("raiz"))).isInstanceOf(NotFoundException.class)
                .hasMessage("No existe la marca nadie");
        assertThat(maker.reachableAsked).isEmpty();
        assertThat(maker.ensured).isEmpty();
    }

    @Test
    void ifSomeFoldersCannotBeCreatedTheRestIsStillDoneSavedAnnouncedAndTheFailuresAreListed() {
        brand("b", false);
        maker.failing.put(abs("raiz/borradores"), "sin permiso");
        maker.failing.put(abs("raiz/encargos/publico"), "disco lleno");

        assertThatThrownBy(() -> service.createBrandFolders("b", abs("raiz"))).isInstanceOf(DomainException.class)
                .hasMessage("No se pudieron crear: Borradores (sin permiso); publico (disco lleno). ¿Está abierto Google Drive para ordenador?");

        assertThat(maker.ensured).hasSize(11);
        assertThat(folders.brand.get("b")).hasSize(7);
        assertThat(events).containsExactly(new FactoryChanged("brand", "b"));
    }

    // ------------------------------------------------------------------ Carpeta pública compartida

    @Test
    void theSharedMarkCountsOnlyWhileTheOrdersFolderIsTheSameOne() {
        brand("b", false);

        assertThat(service.publicShared("b")).isFalse();
        folders.brand.put("b", new EnumMap<>(Map.of(FolderRole.ORDERS, abs("a/encargos"))));
        assertThat(service.publicShared("b")).isFalse();
        share.marked.put("b", abs("a/encargos"));
        assertThat(service.publicShared("b")).isTrue();
        share.marked.put("b", abs("otra/encargos"));
        assertThat(service.publicShared("b")).isFalse();
        folders.brand.put("b", new EnumMap<>(FolderRole.class));
        share.marked.put("b", abs("a/encargos"));
        assertThat(service.publicShared("b")).isFalse();
        assertThatThrownBy(() -> service.publicShared("nadie")).isInstanceOf(NotFoundException.class).hasMessage("No existe la marca nadie");
    }

    @Test
    void markingThePublicFolderAsSharedRemembersTheCurrentOrdersFolderAndUnmarkingForgetsIt() {
        brand("b", false);
        folders.brand.put("b", new EnumMap<>(Map.of(FolderRole.ORDERS, abs("a/encargos"))));

        assertThat(service.setPublicShared("b", true)).isTrue();
        assertThat(share.marked).containsOnly(Map.entry("b", abs("a/encargos")));

        assertThat(service.setPublicShared("b", false)).isFalse();
        assertThat(share.marked).isEmpty();
    }

    @Test
    void theSharedMarkNeedsAnOrdersFolderButUnmarkingDoesNot() {
        brand("b", false);
        share.marked.put("b", abs("a/encargos"));

        assertThatThrownBy(() -> service.setPublicShared("b", true)).isInstanceOf(DomainException.class)
                .hasMessage("La marca no tiene carpeta de Encargos: configura las carpetas primero.");
        assertThat(share.marked).containsKey("b");

        assertThat(service.setPublicShared("b", false)).isFalse();
        assertThat(share.marked).isEmpty();
        assertThatThrownBy(() -> service.setPublicShared("nadie", false)).isInstanceOf(NotFoundException.class).hasMessage("No existe la marca nadie");
    }

    // ------------------------------------------------------------------ Identidad y decisiones

    @Test
    void theIdentityIsSavedTheScreenIsToldAndTheSavedOneIsReturned() {
        brand("b", false);
        BrandIdentity identity = new BrandIdentity("cercano", "lectores", List.of("precios"), List.of(), List.of(), List.of(), "", "", "", "",
                "Compra ya", "#poesia");

        BrandIdentity result = service.saveIdentity("b", identity);

        assertThat(result).isEqualTo(identity);
        assertThat(identities.byBrand).containsEntry("b", identity);
        assertThat(identities.saves).isEqualTo(1);
        assertThat(events).containsExactly(new FactoryChanged("brand", "b"));
    }

    @Test
    void theIdentityOfAnUnknownBrandIsNotFound() {
        assertThatThrownBy(() -> service.saveIdentity("nadie", BrandIdentity.EMPTY)).isInstanceOf(NotFoundException.class)
                .hasMessage("No existe la marca nadie");
        assertThat(identities.saves).isZero();
        assertThat(events).isEmpty();
    }

    @Test
    void aDecisionIsStoredWithoutExtraSpacesStampedWithTheClockAndAnnounced() {
        brand("b", false);

        EditorialDecision decision = service.addDecision("b", "  nada de precios  ");

        assertThat(decision).isEqualTo(new EditorialDecision(1, "nada de precios", NOW));
        assertThat(decisions.decisions("b")).containsExactly(decision);
        assertThat(events).containsExactly(new FactoryChanged("brand", "b"));
    }

    @Test
    void anEmptyDecisionOrOneForAnUnknownBrandIsRejected() {
        brand("b", false);

        assertThatThrownBy(() -> service.addDecision("b", null)).isInstanceOf(IllegalArgumentException.class).hasMessage("Escribe la decisión");
        assertThatThrownBy(() -> service.addDecision("b", "   ")).isInstanceOf(IllegalArgumentException.class).hasMessage("Escribe la decisión");
        assertThatThrownBy(() -> service.addDecision("nadie", "texto")).isInstanceOf(NotFoundException.class).hasMessage("No existe la marca nadie");
        // Con la marca desconocida y el texto vacío manda la marca
        assertThatThrownBy(() -> service.addDecision("nadie", " ")).isInstanceOf(NotFoundException.class);

        assertThat(decisions.all).isEmpty();
        assertThat(events).isEmpty();
    }

    @Test
    void deletingADecisionAnnouncesItAndOneThatDoesNotExistInThatBrandIsNotFound() {
        brand("b", false);
        brand("c", false);
        service.addDecision("b", "una");
        service.addDecision("c", "otra");
        events.clear();

        assertThatThrownBy(() -> service.deleteDecision("c", 1)).isInstanceOf(NotFoundException.class)
                .hasMessage("No existe esa decisión en la marca c");
        assertThat(decisions.all).hasSize(2);
        assertThat(events).isEmpty();

        service.deleteDecision("b", 1);
        assertThat(decisions.decisions("b")).isEmpty();
        assertThat(decisions.decisions("c")).hasSize(1);
        assertThat(events).containsExactly(new FactoryChanged("brand", "b"));
    }
}
