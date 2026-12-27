package com.socialhub.platform.postgres;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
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
        Files.write(marker, List.of("ok", "bin/a"));
        assertThat(PostgresBinaries.complete(target, marker)).as("«ok» junto a más archivos es una lista normal").isFalse();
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
    void aFailingCopyDoesNotBreakTheOthers() throws Exception {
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
}
