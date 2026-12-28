package com.socialhub.backup.adapter.out.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.socialhub.backup.domain.BackupFile;
import com.socialhub.backup.domain.BackupKind;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileBackupStoreUnitTest {

    private final FileBackupStore store = new FileBackupStore();

    @TempDir Path dir;

    private static final String DAILY = "socialhub-2026-11-08-150012-diaria.zip";

    @Test
    void aMissingFolderListsNothing() {
        assertThat(store.list(dir.resolve("no-existe"), true)).isEmpty();
    }

    @Test
    void listReturnsOnlyRegularFilesWithABackupNameWithTheirSizeKindAndLocality() throws Exception {
        Files.write(dir.resolve(DAILY), new byte[] {1, 2, 3});
        Files.writeString(dir.resolve("fotos.zip"), "no");
        Files.createDirectory(dir.resolve("socialhub-2026-11-09-150012-diaria.zip"));
        List<BackupFile> files = store.list(dir, true);
        assertThat(files).hasSize(1);
        BackupFile f = files.getFirst();
        assertThat(f.name()).isEqualTo(DAILY);
        assertThat(f.createdAt()).isEqualTo(LocalDateTime.of(2026, 11, 8, 15, 0, 12));
        assertThat(f.sizeBytes()).isEqualTo(3);
        assertThat(f.kind()).isEqualTo(BackupKind.DAILY);
        assertThat(f.local()).isTrue();
        assertThat(store.list(dir, false).getFirst().local()).isFalse();
    }

    @Test
    void listFailsClearlyWhenTheFolderCannotBeRead() throws Exception {
        Path file = Files.writeString(dir.resolve("archivo"), "x");
        // un archivo no es carpeta: no llega a listarse
        assertThat(store.list(file, true)).isEmpty();
    }

    @Test
    void writeCreatesTheFolderWritesThroughAPartialFileAndLeavesNoPartial() throws Exception {
        Path folder = dir.resolve("a/b");
        store.write(folder, DAILY, out -> {
            assertThat(folder.resolve(DAILY + ".parcial")).exists();
            assertThat(folder.resolve(DAILY)).doesNotExist();
            out.write(new byte[] {9, 8});
        });
        assertThat(Files.readAllBytes(folder.resolve(DAILY))).containsExactly(9, 8);
        assertThat(folder.resolve(DAILY + ".parcial")).doesNotExist();
    }

    @Test
    void writeReplacesAnExistingCopy() throws Exception {
        Files.write(dir.resolve(DAILY), new byte[] {1});
        store.write(dir, DAILY, out -> out.write(new byte[] {2, 2}));
        assertThat(Files.readAllBytes(dir.resolve(DAILY))).containsExactly(2, 2);
    }

    @Test
    void writeFailsWithAMessageThatNamesTheFolderWhenTheWriterFails() {
        assertThatThrownBy(() -> store.write(dir, DAILY, out -> { throw new IOException("disco lleno"); }))
                .isInstanceOf(UncheckedIOException.class)
                .hasMessage("No se pudo guardar la copia en " + dir + ": disco lleno");
    }

    @Test
    void deleteRemovesTheCopyAndToleratesItBeingAlreadyGone() throws Exception {
        Files.write(dir.resolve(DAILY), new byte[] {1});
        store.delete(dir, DAILY);
        assertThat(dir.resolve(DAILY)).doesNotExist();
        store.delete(dir, DAILY);
    }

    @Test
    void deleteRefusesAnythingThatIsNotABackupName() throws Exception {
        Path other = Files.writeString(dir.resolve("fotos.zip"), "no");
        assertThatThrownBy(() -> store.delete(dir, "fotos.zip")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No es una copia: fotos.zip");
        assertThat(other).exists();
    }

    @Test
    void deleteFailsWhenTheCopyIsANonEmptyFolder() throws Exception {
        Path folder = Files.createDirectory(dir.resolve(DAILY));
        Files.writeString(folder.resolve("dentro"), "x");
        assertThatThrownBy(() -> store.delete(dir, DAILY)).isInstanceOf(UncheckedIOException.class)
                .hasMessage("No se pudo borrar la copia " + DAILY);
    }
}
