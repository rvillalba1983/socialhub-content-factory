package com.socialhub.pieces.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Acceso a los archivos de una promoción: solo dentro de sus carpetas, solo formatos conocidos, sin pisar nada. */
class PieceFilesUnitTest {

    @TempDir Path temp;

    private Path drive;
    private Path outside;
    private PieceFiles files;

    @BeforeEach
    void setUp() throws IOException {
        drive = Files.createDirectories(temp.resolve("drive")).toRealPath();
        outside = Files.createDirectories(temp.resolve("fuera")).toRealPath();
        files = new PieceFiles(List.of(drive.toString()), drive);
    }

    @Test
    void withoutAnyAccessibleFolderItIsRejectedWithAHint() {
        assertThatThrownBy(() -> new PieceFiles(List.of(temp.resolve("no-existe").toString(), "ruta\0rota"), drive))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no tiene ninguna carpeta accesible")
                .hasMessageContaining("Añádela en «Recursos» como Carpeta.");
        assertThatThrownBy(() -> new PieceFiles(List.of(), drive)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theSpecFolderMustBeInsideTheFolders() {
        assertThatThrownBy(() -> new PieceFiles(List.of(drive.toString()), outside)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Fuera de las carpetas de la promoción");
        assertThatThrownBy(() -> new PieceFiles(List.of(drive.toString()), drive.resolve("no-existe"))).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("No existe");
    }

    @Test
    void theRootsAreTheRealPathsOfTheExistingFolders() throws IOException {
        Path second = Files.createDirectories(temp.resolve("segunda")).toRealPath();
        PieceFiles two = new PieceFiles(List.of(drive.toString(), temp.resolve("falta").toString(), second.toString()), drive);
        assertThat(two.roots()).containsExactly(drive, second);
    }

    @Test
    void anInputIsFoundRelativeToTheSpecFolderOrByAbsolutePath() throws IOException {
        Path image = Files.write(drive.resolve("foto.PNG"), new byte[10]);
        assertThat(files.input("foto.PNG", PieceFiles.IMAGES, 1)).isEqualTo(image);
        assertThat(files.input(image.toString(), PieceFiles.IMAGES, 1)).isEqualTo(image);
    }

    @Test
    void anInputThatIsNotAFileOrNotThereIsRejected() throws IOException {
        Files.createDirectory(drive.resolve("carpeta.png"));
        assertThatThrownBy(() -> files.input("carpeta.png", PieceFiles.IMAGES, 1)).hasMessage("No es un archivo: carpeta.png");
        assertThatThrownBy(() -> files.input("falta.png", PieceFiles.IMAGES, 1)).hasMessageContaining("No existe");
    }

    @Test
    void anUnknownFormatIsRejectedWithItsExtension() throws IOException {
        Files.write(drive.resolve("doc.pdf"), new byte[1]);
        Files.write(drive.resolve("sin-extension"), new byte[1]);
        assertThatThrownBy(() -> files.input("doc.pdf", PieceFiles.IMAGES, 1)).hasMessage("Formato no admitido (pdf): doc.pdf");
        assertThatThrownBy(() -> files.input("sin-extension", PieceFiles.IMAGES, 1)).hasMessage("Formato no admitido (): sin-extension");
    }

    @Test
    void theSizeLimitIsInclusive() throws IOException {
        Files.write(drive.resolve("justo.jpg"), new byte[1024 * 1024]);
        Files.write(drive.resolve("grande.jpg"), new byte[1024 * 1024 + 1]);
        assertThat(files.input("justo.jpg", PieceFiles.IMAGES, 1)).isEqualTo(drive.resolve("justo.jpg"));
        assertThatThrownBy(() -> files.input("grande.jpg", PieceFiles.IMAGES, 1)).hasMessage("Demasiado grande (más de 1 MB): grande.jpg");
    }

    @Test
    void anInputOutsideTheFoldersIsRejectedEvenWithDotsOrAbsolute() throws IOException {
        Path secret = Files.write(outside.resolve("secreto.png"), new byte[1]);
        assertThatThrownBy(() -> files.input(secret.toString(), PieceFiles.IMAGES, 1)).hasMessageContaining("Fuera de las carpetas");
        assertThatThrownBy(() -> files.input("../fuera/secreto.png", PieceFiles.IMAGES, 1)).hasMessageContaining("Fuera de las carpetas");
    }

    @Test
    void aSymbolicLinkThatLeadsOutsideIsRejected() throws IOException {
        Path secret = Files.write(outside.resolve("secreto.png"), new byte[1]);
        try {
            Files.createSymbolicLink(drive.resolve("enlace.png"), secret);
        } catch (UnsupportedOperationException | IOException | SecurityException e) {
            org.junit.jupiter.api.Assumptions.abort("Sin enlaces simbólicos en este sistema");
        }
        assertThatThrownBy(() -> files.input("enlace.png", PieceFiles.IMAGES, 1)).hasMessageContaining("Fuera de las carpetas");
    }

    @Test
    void theOutputFolderIsCheckedWithoutCreatingAnything() {
        assertThatCode(() -> files.checkOutputDir("salida/nueva")).doesNotThrowAnyException();
        assertThat(drive.resolve("salida")).doesNotExist();
        assertThatThrownBy(() -> files.checkOutputDir(outside.resolve("x").toString())).hasMessageContaining("Fuera de las carpetas");
        assertThatThrownBy(() -> files.checkOutputDir("../fuera")).hasMessageContaining("Fuera de las carpetas");
    }

    @Test
    void theOutputFolderIsCreatedInsideTheFolders() throws IOException {
        Path dir = files.outputDir("salida/nueva");
        assertThat(dir).isEqualTo(drive.resolve("salida").resolve("nueva")).isDirectory();
        assertThat(files.outputDir("salida/nueva")).isEqualTo(dir);
        assertThatThrownBy(() -> files.outputDir(outside.resolve("x").toString())).hasMessageContaining("Fuera de las carpetas");
        assertThat(outside.resolve("x")).doesNotExist();
    }

    @Test
    void canonicalKeepsWhatDoesNotExistAfterTheRealPathOfWhatDoes() {
        assertThat(PieceFiles.canonical(drive.resolve("a/../b/c.txt"))).isEqualTo(drive.resolve("b").resolve("c.txt"));
        assertThat(PieceFiles.canonical(drive)).isEqualTo(drive);
    }

    @Test
    void aFreshNameIsNumberedInsteadOfOverwriting() throws IOException {
        assertThat(PieceFiles.fresh(drive, "pieza", "png")).isEqualTo(drive.resolve("pieza.png"));
        Files.createFile(drive.resolve("pieza.png"));
        assertThat(PieceFiles.fresh(drive, "pieza", "png")).isEqualTo(drive.resolve("pieza_2.png"));
        Files.createFile(drive.resolve("pieza_2.png"));
        assertThat(PieceFiles.fresh(drive, "pieza", "png")).isEqualTo(drive.resolve("pieza_3.png"));
    }

    @Test
    void aBrokenLinkCountsAsTakenWhenNumbering() throws IOException {
        try {
            Files.createSymbolicLink(drive.resolve("rota.png"), drive.resolve("no-existe"));
        } catch (UnsupportedOperationException | IOException | SecurityException e) {
            org.junit.jupiter.api.Assumptions.abort("Sin enlaces simbólicos en este sistema");
        }
        assertThat(PieceFiles.fresh(drive, "rota", "png")).isEqualTo(drive.resolve("rota_2.png"));
    }

    @Test
    void safeNamesAllowLettersDigitsSpacesAndFewSymbols() {
        assertThat(PieceFiles.safeName("Carrusel 1_a-b.v2 ñ")).isEqualTo("Carrusel 1_a-b.v2 ñ");
        assertThat(PieceFiles.safeName("a".repeat(80))).hasSize(80);
        for (String bad : List.of("", "a".repeat(81), "a/b", "a\\b", "a:b", "a\nb", "a*b")) {
            assertThatThrownBy(() -> PieceFiles.safeName(bad)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Nombre de pieza no válido: «" + bad + "». Solo letras, números, espacios, _ . -");
        }
    }

    @Test
    void theExtensionIsTheLowercasedTextAfterTheLastDot() {
        assertThat(PieceFiles.extension(Path.of("a/b/Foto.JPG"))).isEqualTo("jpg");
        assertThat(PieceFiles.extension(Path.of("a.tar.gz"))).isEqualTo("gz");
        assertThat(PieceFiles.extension(Path.of("sin"))).isEmpty();
        assertThat(PieceFiles.extension(Path.of("termina."))).isEmpty();
        assertThat(PieceFiles.extension(Path.of(".oculto"))).isEqualTo("oculto");
    }

    @Test
    void theKnownFormatSets() {
        assertThat(PieceFiles.IMAGES).containsExactlyInAnyOrder("jpg", "jpeg", "png");
        assertThat(PieceFiles.AUDIO).containsExactlyInAnyOrder("mp3", "m4a", "wav", "aac", "ogg");
        assertThat(PieceFiles.VIDEO).containsExactlyInAnyOrder("mp4", "mov", "m4v", "mkv", "webm");
    }
}
