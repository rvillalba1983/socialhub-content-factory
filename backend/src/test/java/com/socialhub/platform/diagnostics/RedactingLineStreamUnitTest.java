package com.socialhub.platform.diagnostics;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** La salida estándar que pasa a arranque.log: por líneas, sin secretos, y la rotación del archivo. */
class RedactingLineStreamUnitTest {

    private int flushes;
    private final ByteArrayOutputStream sink = new ByteArrayOutputStream() {
        @Override public void flush() { flushes++; }
    };
    private final StartupLog.RedactingLineStream stream = new StartupLog.RedactingLineStream(sink);

    @AfterEach
    void close() {
        StartupLog.reset();
    }

    private String written() {
        return sink.toString(StandardCharsets.UTF_8);
    }

    @Test
    void aLineIsWrittenAndFlushedOnlyWhenItEndsWithANewline() throws IOException {
        stream.write("hola".getBytes(StandardCharsets.UTF_8), 0, 4);
        assertThat(written()).isEmpty();
        assertThat(flushes).isZero();
        stream.write('\n');
        assertThat(written()).isEqualTo("hola\n");
        assertThat(flushes).isEqualTo(1);
    }

    @Test
    void eachLineIsWrittenOnceWithoutRepeatingThePreviousOnes() throws IOException {
        stream.write("uno\ndos\ntres\n".getBytes(StandardCharsets.UTF_8));
        assertThat(written()).isEqualTo("uno\ndos\ntres\n");
    }

    @Test
    void secretsNeverReachTheTarget() throws IOException {
        stream.write("conexión password=hunter2 ok\n".getBytes(StandardCharsets.UTF_8));
        assertThat(written()).doesNotContain("hunter2").endsWith("\n").startsWith("conexión");
    }

    @Test
    void aVeryLongLineIsCutAtSixtyFourKilobytes() throws IOException {
        stream.write(new byte[64 * 1024 - 1], 0, 64 * 1024 - 1);
        assertThat(written()).isEmpty();
        stream.write('a');
        assertThat(sink.size()).isEqualTo(64 * 1024);
    }

    @Test
    void flushingAPartialLineKeepsItAndFlushesTheTarget() throws IOException {
        stream.write("parcial".getBytes(StandardCharsets.UTF_8));
        stream.flush();
        assertThat(written()).isEmpty();
        assertThat(flushes).isEqualTo(1);
        stream.write("\n".getBytes(StandardCharsets.UTF_8));
        assertThat(written()).isEqualTo("parcial\n");
        stream.flush();
        assertThat(flushes).isEqualTo(3);
    }

    @Test
    void anEmptyFlushOnlyFlushesTheTarget() throws IOException {
        stream.flush();
        assertThat(written()).isEmpty();
        assertThat(flushes).isEqualTo(1);
    }

    // ------------------------------------------------------------- rotación y archivo

    @Test
    void aFileIsRotatedOnlyWhenItIsBiggerThanTheLimit(@TempDir Path dir) throws IOException {
        Path file = Files.writeString(dir.resolve("arranque.log"), "0123456789");
        StartupLog.rotateIfBig(file, 10);
        assertThat(file).exists();
        StartupLog.rotateIfBig(file, 9);
        assertThat(file).doesNotExist();
        assertThat(dir.resolve("arranque.1.log")).hasContent("0123456789");
    }

    @Test
    void aNameWithoutExtensionGetsDotOne(@TempDir Path dir) throws IOException {
        Path file = Files.writeString(dir.resolve("registro"), "0123456789");
        StartupLog.rotateIfBig(file, 1);
        assertThat(dir.resolve("registro.1")).hasContent("0123456789");
        StartupLog.rotateIfBig(dir.resolve("no-existe"), 1);
    }

    @Test
    void aNameStartingWithADotGetsTheOneBeforeTheName(@TempDir Path dir) throws IOException {
        Path file = Files.writeString(dir.resolve(".registro"), "0123456789");
        StartupLog.rotateIfBig(file, 1);
        assertThat(dir.resolve(".1.registro")).hasContent("0123456789");
    }

    @Test
    void resettingClosesTheFileSoLaterConsoleOutputIsNotWrittenToIt(@TempDir Path dir) throws IOException {
        java.io.PrintStream out = System.out;
        java.io.PrintStream err = System.err;
        try {
            Path file = StartupLog.init(dir.resolve("logs"), true);
            System.out.println("antes");
            StartupLog.reset();
            System.out.println("despues del cierre");
            System.out.flush();
            System.setOut(out);
            System.setErr(err);
            assertThat(Files.readString(file)).contains("antes").doesNotContain("despues");
        } finally {
            System.setOut(out);
            System.setErr(err);
        }
    }

    @Test
    void initRotatesABigPreviousLogReturnsTheFileAndResetForgetsIt(@TempDir Path dir) throws IOException {
        Path logs = Files.createDirectories(dir.resolve("logs"));
        Files.write(logs.resolve("arranque.log"), new byte[2 * 1024 * 1024 + 1]);
        Path file = StartupLog.init(logs, false);
        assertThat(file).isEqualTo(logs.resolve("arranque.log"));
        assertThat(StartupLog.file()).isEqualTo(file);
        assertThat(logs.resolve("arranque.1.log")).hasSize(2 * 1024 * 1024 + 1);
        assertThat(file).isEmptyFile();
        assertThat(StartupLog.init(logs, false)).as("segunda llamada: ya abierto").isEqualTo(file);
        StartupLog.reset();
        assertThat(StartupLog.file()).isNull();
    }
}
