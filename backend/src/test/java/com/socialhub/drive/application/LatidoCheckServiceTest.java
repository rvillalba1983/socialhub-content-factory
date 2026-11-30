package com.socialhub.drive.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LatidoCheckServiceTest {

    static final LocalDate TODAY = LocalDate.of(2026, 11, 30);

    @TempDir
    Path root;

    /** Escribe el latido con la hora de escritura indicada (hora de Madrid). */
    static void writeLatido(Path folder, LocalDate day, LocalTime time) throws Exception {
        Files.createDirectories(folder);
        Path file = Files.writeString(folder.resolve(LatidoCheckService.FILE), "latido");
        Files.setLastModifiedTime(file, FileTime.from(
                ZonedDateTime.of(day, time, LatidoCheckService.ZONE).toInstant()));
    }

    @Test
    void noFoldersMeansNothingToCheck() {
        var result = LatidoCheckService.evaluate(List.of(), TODAY);

        assertThat(result.status()).isEqualTo("IDLE");
    }

    @Test
    void aFolderWithTodaysLatidoIsOk() throws Exception {
        Path generados = root.resolve("generados");
        writeLatido(generados, TODAY, LocalTime.of(0, 10));

        var result = LatidoCheckService.evaluate(List.of(generados), TODAY);

        assertThat(result.status()).isEqualTo("OK");
        assertThat(result.note()).isEqualTo("Latido de hoy en 1 carpeta");
    }

    @Test
    void aFolderWithoutLatidoIsBlockedWithTheReason() throws Exception {
        Path info = root.resolve("info");
        Files.createDirectories(info);

        var result = LatidoCheckService.evaluate(List.of(info), TODAY);

        assertThat(result.status()).isEqualTo("BLOCKED");
        assertThat(result.note()).startsWith("Sin latido de hoy en 1 carpeta: ").endsWith("(sin latido)");
    }

    @Test
    void aLatidoFromYesterdayCountsAsMissing() throws Exception {
        Path info = root.resolve("info");
        writeLatido(info, TODAY.minusDays(1), LocalTime.of(23, 50));

        var result = LatidoCheckService.evaluate(List.of(info), TODAY);

        assertThat(result.status()).isEqualTo("BLOCKED");
        assertThat(result.note()).endsWith("(latido de otro día)");
    }

    @Test
    void aFolderThatIsNotThereIsNotAccessible() {
        Path missing = root.resolve("para-claude");

        var result = LatidoCheckService.evaluate(List.of(missing), TODAY);

        assertThat(result.status()).isEqualTo("BLOCKED");
        assertThat(result.note()).endsWith("(no accesible)");
    }

    @Test
    void theNoteCountsAllProblemsAndNamesTheFirstThree() throws Exception {
        Path a = root.resolve("a");
        Path b = root.resolve("b");
        Path c = root.resolve("c");
        Path d = root.resolve("d");
        Path ok = root.resolve("ok");
        writeLatido(ok, TODAY, LocalTime.of(1, 0));
        Files.createDirectories(a);
        Files.createDirectories(b);
        Files.createDirectories(c);
        Files.createDirectories(d);

        var result = LatidoCheckService.evaluate(List.of(a, b, c, d, ok), TODAY);

        assertThat(result.status()).isEqualTo("BLOCKED");
        assertThat(result.note()).startsWith("Sin latido de hoy en 4 carpetas: ").endsWith("…");
    }
}
