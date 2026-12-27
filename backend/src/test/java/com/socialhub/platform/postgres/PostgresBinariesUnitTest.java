package com.socialhub.platform.postgres;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Set;
import java.util.function.Consumer;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.archivers.tar.TarConstants;
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream;
import org.junit.jupiter.api.Assumptions;
import org.springframework.core.io.ByteArrayResource;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Localizar PostgreSQL: carpeta configurada, comprobación de lo descomprimido, DLL de Visual C++ y borrado. */
class PostgresBinariesUnitTest {

    @TempDir Path root;

    private static String exe(String name) {
        return PostgresBinaries.WINDOWS ? name + ".exe" : name;
    }

    private Path install(String... programs) throws Exception {
        Path bin = Files.createDirectories(root.resolve("pg").resolve("bin"));
        for (String program : programs) Files.writeString(bin.resolve(exe(program)), "x");
        return bin;
    }

    @Test
    void aConfiguredFolderGivesTheThreeProgramsUnderBin() throws Exception {
        Path bin = install("initdb", "pg_ctl", "postgres");
        PostgresBinaries binaries = PostgresBinaries.resolve(root.resolve("pg").toString(), root.resolve("runtime"));
        assertThat(binaries.initdb()).isEqualTo(bin.resolve(exe("initdb")));
        assertThat(binaries.pgCtl()).isEqualTo(bin.resolve(exe("pg_ctl")));
        assertThat(binaries.postgres()).isEqualTo(bin.resolve(exe("postgres")));
    }

    @Test
    void aConfiguredFolderMissingAnyProgramIsAnIncompleteInstallation() throws Exception {
        for (String missing : new String[] {"initdb", "pg_ctl", "postgres"}) {
            Path bin = install("initdb", "pg_ctl", "postgres");
            Files.delete(bin.resolve(exe(missing)));
            assertThatThrownBy(() -> PostgresBinaries.resolve(root.resolve("pg").toString(), root.resolve("runtime")))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Falta " + bin.resolve(exe(missing)) + ". La instalación de PostgreSQL está incompleta.");
        }
    }

    @Test
    void aFolderWithTheProgramAsADirectoryDoesNotCount() throws Exception {
        Path bin = install("initdb", "pg_ctl");
        Files.createDirectory(bin.resolve(exe("postgres")));
        assertThatThrownBy(() -> PostgresBinaries.resolve(root.resolve("pg").toString(), root.resolve("runtime")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Falta");
    }

    // ------------------------------------------------------------- lo descomprimido

    @Test
    void unpackedPostgresIsCompleteOnlyWithAMarkListingFilesThatAllExist() throws Exception {
        Path target = Files.createDirectories(root.resolve("pg-18"));
        Path marker = target.resolve(".complete");
        assertThat(PostgresBinaries.complete(target, marker)).isFalse();
        Files.write(marker, List.of());
        assertThat(PostgresBinaries.complete(target, marker)).as("marca vacía").isFalse();
        Files.write(marker, List.of("ok"));
        assertThat(PostgresBinaries.complete(target, marker)).as("marca antigua").isFalse();
        Files.createDirectories(target.resolve("bin"));
        Files.writeString(target.resolve("bin/a"), "x");
        Files.writeString(target.resolve("bin/b"), "x");
        Files.write(marker, List.of("bin/a", "bin/b"));
        assertThat(PostgresBinaries.complete(target, marker)).isTrue();
        Files.writeString(target.resolve("ok"), "x");
        Files.write(marker, List.of("ok", "bin/a"));
        assertThat(PostgresBinaries.complete(target, marker)).as("«ok» junto a más archivos es una lista normal").isTrue();
        Files.delete(target.resolve("bin/b"));
        Files.write(marker, List.of("bin/a", "bin/b"));
        assertThat(PostgresBinaries.complete(target, marker)).as("falta un archivo").isFalse();
    }

    @Test
    void aMarkThatCannotBeReadMeansIncomplete() throws Exception {
        Path target = Files.createDirectories(root.resolve("pg-18"));
        Path marker = target.resolve(".complete");
        Files.write(marker, new byte[] {(byte) 0xff, (byte) 0xfe, (byte) 0xfd});
        assertThat(PostgresBinaries.complete(target, marker)).isFalse();
    }

    // ------------------------------------------------------------- Visual C++

    @Test
    void theMicrosoftRuntimeIsCopiedFromJavaOnlyWhenMissingAndAvailable() throws Exception {
        Path javaBin = Files.createDirectories(root.resolve("java/bin"));
        Path pgBin = Files.createDirectories(root.resolve("pg/bin"));
        Files.writeString(javaBin.resolve("vcruntime140.dll"), "java-1");
        Files.writeString(javaBin.resolve("msvcp140.dll"), "java-3");
        Files.writeString(pgBin.resolve("msvcp140.dll"), "propia");
        PostgresBinaries.addMicrosoftRuntime(pgBin, javaBin);
        assertThat(pgBin.resolve("vcruntime140.dll")).hasContent("java-1");
        assertThat(pgBin.resolve("msvcp140.dll")).as("no se pisa la que ya había").hasContent("propia");
        assertThat(pgBin.resolve("vcruntime140_1.dll")).as("Java no la trae").doesNotExist();
    }

    @Test
    void aFailingDestinationDoesNotBreakTheCopy() throws Exception {
        Path javaBin = Files.createDirectories(root.resolve("java/bin"));
        Files.writeString(javaBin.resolve("vcruntime140.dll"), "a");
        Files.writeString(javaBin.resolve("vcruntime140_1.dll"), "b");
        Path pgBin = root.resolve("pg-no-existe/bin");
        PostgresBinaries.addMicrosoftRuntime(pgBin, javaBin);
        assertThat(pgBin).doesNotExist();
        assertThat(PostgresBinaries.MICROSOFT_RUNTIME).containsExactly("vcruntime140.dll", "vcruntime140_1.dll", "msvcp140.dll");
    }

    // ------------------------------------------------------------- borrado

    @Test
    void deletingRemovesTheWholeTreeAndToleratesAMissingFolder() throws Exception {
        Path tree = Files.createDirectories(root.resolve("tree/a/b"));
        Files.writeString(tree.resolve("f"), "x");
        Files.writeString(root.resolve("tree/g"), "x");
        PostgresBinaries.deleteRecursively(root.resolve("tree"));
        assertThat(root.resolve("tree")).doesNotExist();
        PostgresBinaries.deleteRecursively(root.resolve("tree"));
    }

    // ------------------------------------------------------------- descomprimir

    private static ByteArrayResource txz(Consumer<TarArchiveOutputStream> entries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (TarArchiveOutputStream tar = new TarArchiveOutputStream(new XZCompressorOutputStream(bytes))) {
            entries.accept(tar);
        }
        return new ByteArrayResource(bytes.toByteArray());
    }

    private static void file(TarArchiveOutputStream tar, String name, String content, int mode) {
        try {
            TarArchiveEntry entry = new TarArchiveEntry(name);
            entry.setMode(mode);
            byte[] data = content.getBytes();
            entry.setSize(data.length);
            tar.putArchiveEntry(entry);
            tar.write(data);
            tar.closeArchiveEntry();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void dir(TarArchiveOutputStream tar, String name) {
        try {
            tar.putArchiveEntry(new TarArchiveEntry(name.endsWith("/") ? name : name + "/"));
            tar.closeArchiveEntry();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void link(TarArchiveOutputStream tar, String name, String to) {
        try {
            TarArchiveEntry entry = new TarArchiveEntry(name, TarConstants.LF_SYMLINK);
            entry.setLinkName(to);
            tar.putArchiveEntry(entry);
            tar.closeArchiveEntry();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void untarWritesFilesDirectoriesAndLinksAndListsOnlyTheFiles() throws Exception {
        Assumptions.assumeFalse(PostgresBinaries.WINDOWS);
        Path target = Files.createDirectories(root.resolve("out"));
        List<String> files = PostgresBinaries.untar(txz(tar -> {
            dir(tar, "bin");
            dir(tar, "lib");
            file(tar, "bin/postgres", "ejecutable", 0755);
            file(tar, "lib/libpq.so.5", "biblioteca", 0644);
            link(tar, "lib/libpq.so", "libpq.so.5");
            link(tar, "bin/pq", "../lib/libpq.so.5");
        }), target);
        assertThat(files).containsExactly("bin/postgres", "lib/libpq.so.5");
        assertThat(target.resolve("bin")).isDirectory();
        assertThat(target.resolve("bin/postgres")).hasContent("ejecutable").isExecutable();
        assertThat(target.resolve("lib/libpq.so.5")).hasContent("biblioteca").isNotEmptyFile();
        assertThat(Files.isExecutable(target.resolve("lib/libpq.so.5"))).isFalse();
        assertThat(Files.isSymbolicLink(target.resolve("lib/libpq.so"))).isTrue();
        assertThat(Files.readSymbolicLink(target.resolve("lib/libpq.so"))).isEqualTo(Path.of("libpq.so.5"));
        assertThat(target.resolve("bin/pq")).hasContent("biblioteca");
    }

    @Test
    void anExistingLinkIsReplacedAndFilesAreOverwritten() throws Exception {
        Assumptions.assumeFalse(PostgresBinaries.WINDOWS);
        Path target = Files.createDirectories(root.resolve("out"));
        Files.createDirectories(target.resolve("lib"));
        Files.writeString(target.resolve("lib/viejo"), "viejo");
        Files.writeString(target.resolve("lib/f"), "antes");
        PostgresBinaries.untar(txz(tar -> {
            file(tar, "lib/nuevo", "nuevo", 0644);
            link(tar, "lib/viejo", "nuevo");
            file(tar, "lib/f", "despues", 0644);
        }), target);
        assertThat(target.resolve("lib/viejo")).hasContent("nuevo");
        assertThat(Files.isSymbolicLink(target.resolve("lib/viejo"))).isTrue();
        assertThat(target.resolve("lib/f")).hasContent("despues");
    }

    @Test
    void anEntryThatEscapesTheTargetIsRejected() throws Exception {
        Path target = Files.createDirectories(root.resolve("out"));
        assertThatThrownBy(() -> PostgresBinaries.untar(txz(tar -> file(tar, "../fuera", "x", 0644)), target))
                .isInstanceOf(IOException.class).hasMessage("Entrada sospechosa en el archivo: ../fuera");
        assertThat(root.resolve("fuera")).doesNotExist();
    }

    @Test
    void aLinkThatPointsOutsideTheTargetIsRejected() throws Exception {
        Assumptions.assumeFalse(PostgresBinaries.WINDOWS);
        Path target = Files.createDirectories(root.resolve("out"));
        assertThatThrownBy(() -> PostgresBinaries.untar(txz(tar -> link(tar, "lib/malo", "../../fuera")), target))
                .isInstanceOf(IOException.class).hasMessage("Enlace sospechoso en el archivo: lib/malo");
        assertThatThrownBy(() -> PostgresBinaries.untar(txz(tar -> link(tar, "lib/abs", "/etc/passwd")), target))
                .isInstanceOf(IOException.class).hasMessage("Enlace sospechoso en el archivo: lib/abs");
        assertThat(target.resolve("lib/malo")).doesNotExist();
    }

    @Test
    void modesBecomePermissionsBitByBitWithOwnerAlwaysAbleToReadAndWrite() {
        assertThat(PostgresBinaries.permissions(0)).containsExactlyInAnyOrder(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);
        assertThat(PostgresBinaries.permissions(0100)).contains(PosixFilePermission.OWNER_EXECUTE).hasSize(3);
        assertThat(PostgresBinaries.permissions(0040)).contains(PosixFilePermission.GROUP_READ).hasSize(3);
        assertThat(PostgresBinaries.permissions(0010)).contains(PosixFilePermission.GROUP_EXECUTE).hasSize(3);
        assertThat(PostgresBinaries.permissions(0004)).contains(PosixFilePermission.OTHERS_READ).hasSize(3);
        assertThat(PostgresBinaries.permissions(0001)).contains(PosixFilePermission.OTHERS_EXECUTE).hasSize(3);
        Set<PosixFilePermission> all = PostgresBinaries.permissions(0777);
        assertThat(all).doesNotContain(PosixFilePermission.GROUP_WRITE, PosixFilePermission.OTHERS_WRITE).hasSize(7);
    }
}
