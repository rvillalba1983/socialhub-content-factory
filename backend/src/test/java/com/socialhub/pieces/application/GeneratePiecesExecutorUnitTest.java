package com.socialhub.pieces.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.pieces.domain.BrandLook;
import com.socialhub.pieces.domain.LoadedSpec;
import com.socialhub.pieces.domain.PieceBatch;
import com.socialhub.pieces.domain.PieceFiles;
import com.socialhub.pieces.domain.PieceResult;
import com.socialhub.pieces.domain.PromoSpec;
import com.socialhub.production.ResourceUnavailableException;
import com.socialhub.production.TaskRun;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.PublishingCommands;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

class GeneratePiecesExecutorUnitTest {

    @TempDir Path folder;

    private final SpecReader reader = mock(SpecReader.class);
    private final PieceGenerator generator = mock(PieceGenerator.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final PiecePublications publications = mock(PiecePublications.class);
    private final PublishingCommands publishing = mock(PublishingCommands.class);
    private final BrandLooks looks = mock(BrandLooks.class);
    private final GenerationSetups setups = mock(GenerationSetups.class);
    private final GeneratePiecesExecutor executor =
            new GeneratePiecesExecutor(reader, generator, promotions, publications, publishing, looks, setups);
    private final TaskRun run = mock(TaskRun.class);

    @BeforeEach
    void setUp() {
        when(run.promotionId()).thenReturn("p");
        when(promotions.driveFolders("p")).thenReturn(List.of(folder.toString()));
    }

    @Test
    void identifiesItselfAndWaitsAtMostFortyFiveMinutes() {
        assertThat(executor.type()).isEqualTo("GENERATE_PIECES");
        assertThat(executor.agentName()).isEqualTo("Piezas · Java 2D y FFmpeg");
        assertThat(executor.timeout()).isEqualTo(Duration.ofMinutes(45));
    }

    @Test
    void aTaskWithoutPromotionOrSpecIsRejected() {
        when(run.promotionId()).thenReturn(null);
        assertThatThrownBy(() -> executor.run(run)).isInstanceOf(IllegalStateException.class).hasMessage("La tarea no tiene promoción");
        when(run.promotionId()).thenReturn("p");
        when(run.inputs()).thenReturn(List.of());
        assertThatThrownBy(() -> executor.run(run)).isInstanceOf(IllegalStateException.class).hasMessage("La tarea no indica el spec.json");
    }

    @Test
    void generatesAttachesTheFilesToTheirPublicationAndSummarises() throws Exception {
        Path spec = Files.createFile(folder.resolve("spec.json"));
        Path a = folder.resolve("a.png"), b = folder.resolve("b.png"), c = folder.resolve("c.png");
        PromoSpec promoSpec = new PromoSpec(null, null, null, List.of());
        PieceFiles files = mock(PieceFiles.class);
        when(run.inputs()).thenReturn(List.of(spec.toString()));
        when(reader.load(spec.toString(), List.of(folder.toString()))).thenReturn(new LoadedSpec(spec, promoSpec, files));
        BrandLook look = new BrandLook(null, null);
        when(looks.of("p")).thenReturn(look);
        PieceResult withPub = new PieceResult("uno", "carrusel", "pub1", List.of(a, b),
                List.of(new PieceResult.Source(a, 3, "img.png")), new PromoSpec.Sound("solo", "t.mp3"));
        PieceResult noPub = new PieceResult("dos", "carrusel", null, List.of(c));
        PieceResult noFiles = new PieceResult("tres", "carrusel", "pub2", List.of());
        Path out = folder.resolve("salida");
        when(generator.generate(any(), any(), any(), any(), any(), any())).thenReturn(new PieceBatch(out, List.of(withPub, noPub, noFiles), null));
        when(publishing.attachGeneratedPieces(eq("p"), eq("pub1"), any(), any())).thenReturn(2);

        String result = executor.run(run);

        assertThat(result).isEqualTo("3 piezas (3 archivos) en " + out);
        verify(run).log("Spec leído: 0 piezas");
        verify(run).log("uno: 2 archivos asociados a la publicación pub1");
        verify(publications).check("p", promoSpec);
        @SuppressWarnings("unchecked") ArgumentCaptor<List<PublishingCommands.GeneratedFile>> generated = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<PublishingCommands.SoundChoice> sound = ArgumentCaptor.forClass(PublishingCommands.SoundChoice.class);
        verify(publishing).attachGeneratedPieces(eq("p"), eq("pub1"), generated.capture(), sound.capture());
        assertThat(generated.getValue()).containsExactly(new PublishingCommands.GeneratedFile(a, 3, "img.png"),
                new PublishingCommands.GeneratedFile(b, null, null));
        assertThat(sound.getValue()).isEqualTo(new PublishingCommands.SoundChoice("solo", "t.mp3"));
        verify(publishing, never()).attachGeneratedPieces(eq("p"), eq("pub2"), any(), any());
    }

    @Test
    void aPieceWithoutSoundAttachesWithoutSoundAndTheReadmeIsNamed() throws Exception {
        Path spec = Files.createFile(folder.resolve("spec.json"));
        when(run.inputs()).thenReturn(List.of(spec.toString()));
        when(reader.load(any(), any())).thenReturn(new LoadedSpec(spec, new PromoSpec(null, null, null, List.of()), mock(PieceFiles.class)));
        PieceResult piece = new PieceResult("uno", "carrusel", "pub1", List.of(folder.resolve("a.png")));
        when(generator.generate(any(), any(), any(), any(), any(), any())).thenReturn(new PieceBatch(folder, List.of(piece), folder.resolve("LEEME.txt")));
        assertThat(executor.run(run)).isEqualTo("1 piezas (1 archivos) en " + folder + " · LEEME: LEEME.txt");
        verify(publishing).attachGeneratedPieces(eq("p"), eq("pub1"), any(), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void runBlocksBeforeReadingWhenTheFolderOfTheSpecIsNotThere() throws Exception {
        Path missing = folder.resolve("G");
        when(promotions.driveFolders("p")).thenReturn(List.of(missing.toString()));
        when(run.inputs()).thenReturn(List.of(missing.resolve("spec.json").toString()));
        assertThatThrownBy(() -> executor.run(run)).isInstanceOf(ResourceUnavailableException.class);
        verify(reader, never()).load(any(), any());
    }

    @Test
    void aSpecInsideAMissingFolderBlocksTheTaskInsteadOfFailing() {
        Path missing = folder.resolve("G");
        String spec = missing.resolve("spec.json").toString();
        assertThatThrownBy(() -> GeneratePiecesExecutor.requireFolderOf(spec, List.of(missing.toString())))
                .isInstanceOf(ResourceUnavailableException.class)
                .hasMessageContaining("La carpeta «" + missing + "» no está disponible en este ordenador");
    }

    @Test
    void anExistingFolderAnOtherFolderOrAnInvalidPathDoNotBlock() throws IOException {
        Path spec = folder.resolve("spec.json");
        assertThatCode(() -> GeneratePiecesExecutor.requireFolderOf(spec.toString(), List.of(folder.toString()))).doesNotThrowAnyException();
        assertThatCode(() -> GeneratePiecesExecutor.requireFolderOf(spec.toString(), List.of(folder.resolve("otra").toString()))).doesNotThrowAnyException();
        assertThatCode(() -> GeneratePiecesExecutor.requireFolderOf("ruta\0rota", List.of(folder.toString()))).doesNotThrowAnyException();
        assertThatCode(() -> GeneratePiecesExecutor.requireFolderOf(spec.toString(), List.of("ruta\0rota", folder.toString()))).doesNotThrowAnyException();
    }

    @Test
    void theCanonicalPathResolvesWhatExistsAndKeepsTheRest() throws IOException {
        Path real = folder.toRealPath();
        assertThat(GeneratePiecesExecutor.canonical(folder.resolve("a/../nuevo/x.json"))).isEqualTo(real.resolve("nuevo/x.json"));
        assertThat(GeneratePiecesExecutor.canonical(folder)).isEqualTo(real);
    }
}
