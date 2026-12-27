package com.socialhub.platform.diagnostics;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Recogida y limpieza de los informes de fallo fatal de la JVM, con su rastro en arranque.log. */
class JvmCrashReportsUnitTest {

    @TempDir Path dir;

    @AfterEach
    void close() {
        StartupLog.reset();
    }

    private Path report(Path folder, String name, String content, Instant when) throws IOException {
        Files.createDirectories(folder);
        Path file = Files.writeString(folder.resolve(name), content);
        Files.setLastModifiedTime(file, FileTime.from(when));
        return file;
    }

    private String log() throws IOException {
        return Files.readString(dir.resolve("logs").resolve(StartupLog.FILE_NAME));
    }

    private Instant ago(long days) {
        return Instant.now().minus(days, ChronoUnit.DAYS);
    }

    @Test
    void onlyReportsNamingSocialHubAreMovedAndEachOneIsLogged() throws Exception {
        StartupLog.init(dir.resolve("logs"), false);
        Path loose = dir.resolve("tmp");
        report(loose, "hs_err_pid1.log", "java.exe\nC:\\SocialHub\\app", Instant.now());
        report(loose, "hs_err_pid2.log", "otro programa de Java", Instant.now());
        report(loose, "hs_err_pid3.txt", "SocialHub", Instant.now());
        report(loose, "otro.log", "SocialHub", Instant.now());
        Path logs = dir.resolve("logs");
        List<Path> kept = JvmCrashReports.collect(logs, List.of(loose, dir.resolve("no-existe")));
        assertThat(kept).containsExactly(logs.resolve("hs_err_pid1.log"));
        assertThat(loose.resolve("hs_err_pid1.log")).doesNotExist();
        assertThat(loose.resolve("hs_err_pid2.log")).exists();
        assertThat(loose.resolve("hs_err_pid3.txt")).exists();
        assertThat(loose.resolve("otro.log")).exists();
        assertThat(log()).contains("[arranque] Se ha recogido un informe de fallo fatal de la JVM de una ejecución anterior: "
                + logs.resolve("hs_err_pid1.log"))
                .contains("[arranque] Hay 1 informe(s) de fallo fatal de la JVM en " + logs + " (el más reciente: hs_err_pid1.log)");
    }

    @Test
    void theMostRecentOneIsNamedAndTheListGoesNewestFirst() throws Exception {
        StartupLog.init(dir.resolve("logs"), false);
        Path logs = dir.resolve("logs");
        report(logs, "hs_err_pid1.log", "x", ago(5));
        report(logs, "hs_err_pid2.log", "x", ago(1));
        report(logs, "hs_err_pid3.log", "x", ago(9));
        List<Path> kept = JvmCrashReports.collect(logs, List.of());
        assertThat(kept).extracting(p -> p.getFileName().toString()).containsExactly("hs_err_pid2.log", "hs_err_pid1.log", "hs_err_pid3.log");
        assertThat(log()).contains("Hay 3 informe(s)").contains("(el más reciente: hs_err_pid2.log)");
    }

    @Test
    void withoutReportsNothingIsLogged() throws Exception {
        StartupLog.init(dir.resolve("logs"), false);
        assertThat(JvmCrashReports.collect(dir.resolve("logs"), List.of())).isEmpty();
        assertThat(log()).doesNotContain("informe");
    }

    @Test
    void reportsOlderThanSixtyDaysAreDeletedAndYoungerOnesKept() throws Exception {
        Path logs = dir.resolve("logs");
        report(logs, "hs_err_pid1.log", "x", ago(59));
        report(logs, "hs_err_pid2.log", "x", ago(61));
        List<Path> kept = JvmCrashReports.collect(logs, List.of());
        assertThat(kept).containsExactly(logs.resolve("hs_err_pid1.log"));
        assertThat(logs.resolve("hs_err_pid2.log")).doesNotExist();
    }

    @Test
    void onlyTheTenNewestAreKept() throws Exception {
        Path logs = dir.resolve("logs");
        for (int i = 1; i <= 11; i++) report(logs, "hs_err_pid" + i + ".log", "x", ago(i));
        List<Path> kept = JvmCrashReports.collect(logs, List.of());
        assertThat(kept).hasSize(10);
        assertThat(logs.resolve("hs_err_pid10.log")).exists();
        assertThat(logs.resolve("hs_err_pid11.log")).doesNotExist();
        List<Path> again = JvmCrashReports.collect(logs, List.of());
        assertThat(again).hasSize(10);
    }

    @Test
    void aProblemIsLoggedAndNothingIsReturned() throws Exception {
        StartupLog.init(dir.resolve("logs"), false);
        Path notAFolder = Files.writeString(dir.resolve("archivo"), "x");
        assertThat(JvmCrashReports.collect(notAFolder, List.of())).isEmpty();
        assertThat(log()).contains("[ERROR] No se pudieron revisar los informes de fallo de la JVM");
    }

    @Test
    void socialHubMustAppearInTheFirstFourHundredLinesInAnyCase() throws Exception {
        Path inLine400 = Files.writeString(dir.resolve("a.log"), "x\n".repeat(399) + "Mi SOCIALHUB\n");
        Path inLine401 = Files.writeString(dir.resolve("b.log"), "x\n".repeat(400) + "socialhub\n");
        assertThat(JvmCrashReports.belongsToSocialHub(inLine400)).isTrue();
        assertThat(JvmCrashReports.belongsToSocialHub(inLine401)).isFalse();
        assertThat(JvmCrashReports.belongsToSocialHub(dir.resolve("no-existe.log"))).isFalse();
        Path binary = Files.write(dir.resolve("c.log"), new byte[] {(byte) 0xff, (byte) 0xfe, 's', 'o', 'c', 'i', 'a', 'l', 'h', 'u', 'b'});
        assertThat(JvmCrashReports.belongsToSocialHub(binary)).as("se lee como ISO-8859-1, nunca falla").isTrue();
        assertThat(new String(new byte[] {'x'}, StandardCharsets.ISO_8859_1)).isEqualTo("x");
    }
}
