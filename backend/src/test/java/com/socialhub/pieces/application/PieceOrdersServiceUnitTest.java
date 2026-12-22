package com.socialhub.pieces.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.pieces.PieceOrders;
import com.socialhub.pieces.domain.LoadedSpec;
import com.socialhub.pieces.domain.PieceFiles;
import com.socialhub.pieces.domain.PieceOrder;
import com.socialhub.pieces.domain.PieceOrderRepository;
import com.socialhub.pieces.domain.PromoSpec;
import com.socialhub.production.ProductionTasks;
import com.socialhub.production.TaskRequest;
import com.socialhub.promotion.PromotionQueries;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

/** Los encargos de piezas: la carpeta vigilada de cada promoción y su conversión en tareas. */
class PieceOrdersServiceUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @TempDir Path drive;

    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final ProductionTasks production = mock(ProductionTasks.class);
    private final SpecReader reader = mock(SpecReader.class);
    private final PieceOrderRepository orders = mock(PieceOrderRepository.class);
    private final PiecePublications publications = mock(PiecePublications.class);
    private final PieceGenerator generator = mock(PieceGenerator.class);
    private final GenerationSetups setups = mock(GenerationSetups.class);
    private final PieceOrdersService service = new PieceOrdersService(promotions, production, reader, orders,
            Clock.fixed(NOW, ZoneOffset.UTC), publications, generator, setups);

    private Path watched;

    @BeforeEach
    void setUp() throws IOException {
        watched = Files.createDirectories(drive.resolve("SocialHub").resolve("encargos"));
        when(promotions.ordersFolder(anyString())).thenReturn(Optional.empty());
        when(promotions.driveFolders("p")).thenReturn(List.of(drive.toString()));
        when(orders.findBySpec(anyString(), any())).thenReturn(Optional.empty());
        when(production.submitTask(any(), anyString())).thenReturn("task-1");
    }

    private Path spec(String name) throws IOException {
        Path file = Files.writeString(watched.resolve(name), "{}");
        Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.from(Instant.parse("2026-11-30T08:00:00.123456Z")));
        return file;
    }

    private static Instant modifiedOf(Path file) throws IOException {
        return Files.getLastModifiedTime(file).toInstant().truncatedTo(ChronoUnit.MILLIS);
    }

    @Test
    void withoutAnyFolderThereIsNothingToWatch() {
        when(promotions.driveFolders("sin")).thenReturn(List.of());
        assertThat(service.specs("sin")).isEqualTo(new PieceOrders.Watched(null, List.of()));
    }

    @Test
    void aWatchedFolderThatDoesNotExistShowsItsPathAndNoSpecs() {
        when(promotions.driveFolders("otra")).thenReturn(List.of(drive.resolve("nada").toString()));
        assertThat(service.specs("otra")).isEqualTo(new PieceOrders.Watched(drive.resolve("nada").resolve("SocialHub").resolve("encargos").toString(), List.of()));
    }

    @Test
    void theOrdersFolderOfThePromotionWinsOverTheWatchedOne() throws IOException {
        Path own = Files.createDirectories(drive.resolve("encargos-propios"));
        Files.writeString(own.resolve("a.json"), "{}");
        when(promotions.ordersFolder("p")).thenReturn(Optional.of(own.toString()));
        assertThat(service.specs("p").folder()).isEqualTo(own.toString());
        assertThat(service.specs("p").items()).extracting(PieceOrders.SpecFile::name).containsExactly("a.json");
    }

    @Test
    void listsOnlyJsonFilesSortedWithTheirTaskIfOrdered() throws IOException {
        Path b = spec("b.JSON");
        Path a = spec("a.json");
        spec("notas.txt");
        Files.createDirectory(watched.resolve("carpeta.json"));
        when(orders.findBySpec(a.toString(), modifiedOf(a))).thenReturn(Optional.of(new PieceOrder("p", a.toString(), modifiedOf(a), "t-9", NOW)));

        PieceOrders.Watched result = service.specs("p");

        assertThat(result.folder()).isEqualTo(watched.toString());
        assertThat(result.items()).containsExactly(
                new PieceOrders.SpecFile(a.toString(), "a.json", modifiedOf(a), "t-9"),
                new PieceOrders.SpecFile(b.toString(), "b.JSON", modifiedOf(b), null));
    }

    @Test
    void theModifiedTimeIsTruncatedToMilliseconds() throws IOException {
        Path a = spec("a.json");
        assertThat(service.specs("p").items().getFirst().modifiedAt()).isEqualTo(Instant.parse("2026-11-30T08:00:00.123Z"));
    }

    @Test
    void orderingChecksTheSpecAndSubmitsATaskThatIsRecorded() throws IOException {
        Path file = spec("spec.json");
        PromoSpec promoSpec = new PromoSpec(null, null, null, List.of());
        GenerationSetup setup = mock(GenerationSetup.class);
        when(reader.load(file.toString(), List.of(drive.toString()))).thenReturn(new LoadedSpec(file, promoSpec, mock(PieceFiles.class)));
        when(setups.of("p", promoSpec)).thenReturn(setup);

        assertThat(service.order("p", file.toString())).isEqualTo("task-1");

        verify(publications).check("p", promoSpec);
        verify(generator).checkTemplates(org.mockito.ArgumentMatchers.eq(promoSpec), org.mockito.ArgumentMatchers.eq(setup), any());
        ArgumentCaptor<TaskRequest> request = ArgumentCaptor.forClass(TaskRequest.class);
        verify(production).submitTask(request.capture(), org.mockito.ArgumentMatchers.eq("Piezas · Java 2D y FFmpeg"));
        assertThat(request.getValue()).isEqualTo(new TaskRequest("gen", "p", "GENERATE_PIECES", "Piezas · spec.json",
                "Generar las piezas del spec (0 piezas) en las carpetas de la promoción, sin sobrescribir nada.",
                List.of(file.toString()), List.of()));
        verify(orders).save(new PieceOrder("p", file.toString(), modifiedOf(file), "task-1", NOW));
    }

    @Test
    void anInvalidSpecIsNotSubmitted() throws IOException {
        Path file = spec("spec.json");
        PromoSpec promoSpec = new PromoSpec(null, null, null, List.of());
        when(reader.load(anyString(), any())).thenReturn(new LoadedSpec(file, promoSpec, mock(PieceFiles.class)));
        doThrow(new IllegalArgumentException("mal")).when(publications).check("p", promoSpec);
        assertThatThrownBy(() -> service.order("p", file.toString())).hasMessage("mal");
        verify(production, never()).submitTask(any(), anyString());
        verify(orders, never()).save(any());
    }

    @Test
    void newSpecsInTheWatchedFolderBecomeTasksOnlyOnce() throws IOException {
        Path fresh = spec("nuevo.json");
        Path ordered = spec("hecho.json");
        when(promotions.promotionIds()).thenReturn(List.of("p"));
        when(orders.findBySpec(ordered.toString(), modifiedOf(ordered))).thenReturn(Optional.of(new PieceOrder("p", ordered.toString(), modifiedOf(ordered), "t-0", NOW)));

        service.orderNewSpecs();

        ArgumentCaptor<TaskRequest> request = ArgumentCaptor.forClass(TaskRequest.class);
        verify(production).submitTask(request.capture(), anyString());
        assertThat(request.getValue().title()).isEqualTo("Piezas · nuevo.json");
        assertThat(request.getValue().goal()).contains("(desde la carpeta vigilada)");
        verify(orders).save(new PieceOrder("p", fresh.toString(), modifiedOf(fresh), "task-1", NOW));
    }

    @Test
    void aSpecWithATaskButNoOrderRecordIsLeftAlone() throws IOException {
        Path file = spec("con-tarea.json");
        when(promotions.promotionIds()).thenReturn(List.of("p"));
        when(orders.findBySpec(file.toString(), modifiedOf(file))).thenReturn(Optional.of(new PieceOrder("p", file.toString(), modifiedOf(file), "t", NOW)));
        service.orderNewSpecs();
        verify(production, never()).submitTask(any(), anyString());
    }

    @Test
    void aSpecAlreadyOrderedWithoutATaskIsNotOrderedAgain() throws IOException {
        Path file = spec("sin-tarea.json");
        when(promotions.promotionIds()).thenReturn(List.of("p"));
        when(orders.findBySpec(file.toString(), modifiedOf(file))).thenReturn(Optional.of(new PieceOrder("p", file.toString(), modifiedOf(file), null, NOW)));
        service.orderNewSpecs();
        verify(production, never()).submitTask(any(), anyString());
    }

    @Test
    void aPromotionThatFailsDoesNotStopTheNext() throws IOException {
        Path file = spec("nuevo.json");
        when(promotions.promotionIds()).thenReturn(List.of("rota", "p"));
        when(promotions.driveFolders("rota")).thenThrow(new IllegalStateException("fallo"));
        service.orderNewSpecs();
        verify(orders).save(new PieceOrder("p", file.toString(), modifiedOf(file), "task-1", NOW));
    }
}
