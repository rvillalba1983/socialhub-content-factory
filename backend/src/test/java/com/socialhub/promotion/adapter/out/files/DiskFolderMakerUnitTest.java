package com.socialhub.promotion.adapter.out.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Crear y comprobar carpetas en el disco de verdad (en un directorio temporal). */
class DiskFolderMakerUnitTest {

    private final DiskFolderMaker maker = new DiskFolderMaker();

    @TempDir Path dir;

    @Test
    void ensureCreatesMissingFoldersWithTheirParentsAndSaysSo() {
        Path target = dir.resolve("a/b/c");
        assertThat(maker.ensure(target.toString())).isTrue();
        assertThat(target).isDirectory();
    }

    @Test
    void ensureOnAnExistingFolderDoesNothingAndSaysSo() {
        assertThat(maker.ensure(dir.toString())).isFalse();
    }

    @Test
    void ensureFailsClearlyWhenAFileIsInTheWay() throws Exception {
        Path file = Files.writeString(dir.resolve("archivo"), "x");
        String location = file.resolve("hija").toString();
        assertThatThrownBy(() -> maker.ensure(location)).isInstanceOf(UncheckedIOException.class)
                .hasMessageStartingWith("No se pudo crear la carpeta " + location + ": ");
    }

    @Test
    void anExistingFolderIsReachable() {
        assertThat(maker.reachable(dir.toString())).isTrue();
    }

    @Test
    void aMissingFolderUnderAnExistingRootIsReachableBecauseItCanBeCreated() {
        assertThat(maker.reachable(dir.resolve("nueva/otra").toString())).isTrue();
    }

    @Test
    void aFileIsNotAFolderSoItIsNotReachable() throws Exception {
        Path file = Files.writeString(dir.resolve("archivo"), "x");
        assertThat(maker.reachable(file.toString())).isFalse();
    }

    @Test
    void aRelativePathHasNoRootAndIsJudgedByItself() {
        assertThat(maker.reachable("carpeta-que-no-existe-" + System.nanoTime())).isTrue();
    }

    @Test
    void anInvalidPathIsNotReachable() {
        assertThat(maker.reachable("a\0b")).isFalse();
    }

    @Test
    void aRootThatDoesNotExistIsNotReachable() {
        boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
        org.junit.jupiter.api.Assumptions.assumeTrue(windows);
        Character free = null;
        for (char letter = 'Z'; letter >= 'D'; letter--) {
            if (!Files.isDirectory(Path.of(letter + ":\\"))) { free = letter; break; }
        }
        org.junit.jupiter.api.Assumptions.assumeTrue(free != null);
        assertThat(maker.reachable(free + ":\\no-existe\\carpeta")).isFalse();
    }
}
