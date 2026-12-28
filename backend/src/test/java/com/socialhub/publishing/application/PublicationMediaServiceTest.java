package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.platform.NotFoundException;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.PublicationMedia;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.PublicationFile;
import com.socialhub.publishing.domain.PublicationFileRepository;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationRepository;
import com.socialhub.publishing.domain.PublicationStatus;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * La vista previa de un archivo de una publicación: solo se sirve lo que está en una carpeta de Drive de su promoción,
 * con el tipo que toca, y cada fallo dice qué pasa. Sin Spring: los puertos son mocks y los archivos, reales en una
 * carpeta temporal.
 */
class PublicationMediaServiceTest {

    private static final String PUB = "pub-1";
    private static final String PROMO = "promo";
    private static final String NOT_FOUND = "No se encuentra ese archivo en la publicación";
    private static final String GONE = "El archivo ya no está en este ordenador";

    @TempDir Path temp;

    private final PublicationRepository publications = mock(PublicationRepository.class);
    private final PublicationFileRepository files = mock(PublicationFileRepository.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final PublicationMediaService service = new PublicationMediaService(publications, files, promotions);
    private Path folder;

    @BeforeEach
    void setUp() throws IOException {
        folder = Files.createDirectories(temp.resolve("promo-folder"));
        when(publications.findById(PUB)).thenReturn(Optional.of(Publication.builder().id(PUB).promotionId(PROMO)
                .platform(Platform.INSTAGRAM).type("Post").title("t").scheduledOn(LocalDate.of(2026, 12, 10))
                .scheduledTime(LocalTime.NOON).status(PublicationStatus.IDEA).hashtags("").build()));
        when(promotions.driveFolders(PROMO)).thenReturn(List.of(folder.toString()));
    }

    private PublicationFile attach(Path path) {
        var file = new PublicationFile(path.toString(), PublicationFile.Origin.MANUAL, Instant.now());
        when(files.files(PUB)).thenReturn(List.of(file));
        return file;
    }

    private PublicationFile attachRaw(String path) {
        var file = new PublicationFile(path, PublicationFile.Origin.MANUAL, Instant.now());
        when(files.files(PUB)).thenReturn(List.of(file));
        return file;
    }

    private Path write(Path dir, String name, int bytes) throws IOException {
        Files.createDirectories(dir);
        return Files.write(dir.resolve(name), new byte[bytes]);
    }

    private void refuses(String fileId, String message) {
        assertThatThrownBy(() -> service.open(PUB, fileId)).isInstanceOf(NotFoundException.class).hasMessage(message);
    }

    // ------------------------------------------------------------------ Lo que se sirve

    @Test
    void aFileInsideAPromotionFolderIsServedWithItsRealPathTypeAndSize() throws IOException {
        Path image = write(folder, "foto.JPG", 1234);
        var file = attach(image);

        PublicationMedia.Media media = service.open(PUB, file.id());

        assertThat(media.path()).isEqualTo(image.toRealPath());
        assertThat(media.mimeType()).isEqualTo("image/jpeg");
        assertThat(media.size()).isEqualTo(1234);
    }

    @Test
    void aFileInASubfolderIsServedToo() throws IOException {
        Path video = write(folder.resolve("sub"), "clip.mp4", 10);
        var file = attach(video);

        assertThat(service.open(PUB, file.id()).mimeType()).isEqualTo("video/mp4");
    }

    @Test
    void theFolderMayBeTheSecondOneOrBeFollowedByAnUnavailableOne() throws IOException {
        Path other = Files.createDirectories(temp.resolve("otra"));
        Path image = write(other, "foto.png", 5);
        when(promotions.driveFolders(PROMO)).thenReturn(List.of(
                temp.resolve("no-existe").toString(), "carpeta\0rota", folder.toString(), other.toString()));
        var file = attach(image);

        assertThat(service.open(PUB, file.id()).size()).isEqualTo(5);
    }

    @Test
    void aSymbolicLinkIsServedWhenItsTargetIsInsideTheFolder() throws IOException {
        Path real = write(folder, "real.png", 7);
        Path link = temp.resolve("enlace.png");
        try {
            Files.createSymbolicLink(link, real);
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            Assumptions.abort("Este sistema no deja crear enlaces simbólicos");
        }
        var file = attach(link);

        assertThat(service.open(PUB, file.id()).path()).isEqualTo(real.toRealPath());
    }

    // ------------------------------------------------------------------ Lo que se niega

    @Test
    void anUnknownPublicationIsNotFound() {
        when(publications.findById("nada")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.open("nada", "x")).isInstanceOf(NotFoundException.class).hasMessage(NOT_FOUND);
    }

    @Test
    void aFileThatIsNotInThePublicationIsNotFound() throws IOException {
        attach(write(folder, "foto.png", 1));

        refuses("0000000000000000", NOT_FOUND);
    }

    @Test
    void aPublicationWithoutFilesIsNotFound() {
        when(files.files(PUB)).thenReturn(List.of());

        refuses("0000000000000000", NOT_FOUND);
    }

    @Test
    void aTypeThatCannotBeShownSaysSo() throws IOException {
        var file = attach(write(folder, "notas.txt", 1));

        refuses(file.id(), "Este tipo de archivo no se puede enseñar aquí");
    }

    @Test
    void aFileThatIsGoneSaysSo() {
        var file = attach(folder.resolve("borrado.png"));

        refuses(file.id(), GONE);
    }

    @Test
    void aPathThatCannotBeReadSaysTheFileIsGone() {
        var file = attachRaw("carpeta\0rota/foto.png");

        refuses(file.id(), GONE);
    }

    @Test
    void aFolderWithAnImageNameIsNotAFile() throws IOException {
        Path directory = Files.createDirectories(folder.resolve("falsa.png"));
        var file = attach(directory);

        refuses(file.id(), NOT_FOUND);
    }

    @Test
    void aFileOutsideThePromotionFoldersIsNotFound() throws IOException {
        var file = attach(write(temp.resolve("fuera"), "foto.png", 1));

        refuses(file.id(), NOT_FOUND);
    }

    @Test
    void aSiblingFolderWithTheSamePrefixIsNotInside() throws IOException {
        var file = attach(write(temp.resolve("promo-folder-evil"), "foto.png", 1));

        refuses(file.id(), NOT_FOUND);
    }

    @Test
    void aPromotionWithoutFoldersServesNothing() throws IOException {
        when(promotions.driveFolders(PROMO)).thenReturn(List.of());
        var file = attach(write(folder, "foto.png", 1));

        refuses(file.id(), NOT_FOUND);
    }

    @Test
    void theFoldersOfAnotherPromotionDoNotCount() throws IOException {
        when(promotions.driveFolders(PROMO)).thenReturn(List.of());
        when(promotions.driveFolders("otra")).thenReturn(List.of(folder.toString()));
        var file = attach(write(folder, "foto.png", 1));

        refuses(file.id(), NOT_FOUND);
    }

    @Test
    void aLinkThatEscapesTheFolderIsNotFound() throws IOException {
        Path outside = write(temp.resolve("fuera"), "secreto.png", 3);
        Path link = folder.resolve("atajo.png");
        try {
            Files.createSymbolicLink(link, outside);
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            Assumptions.abort("Este sistema no deja crear enlaces simbólicos");
        }
        var file = attach(link);

        refuses(file.id(), NOT_FOUND);
    }
}
