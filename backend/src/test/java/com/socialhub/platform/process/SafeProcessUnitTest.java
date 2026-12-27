package com.socialhub.platform.process;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.socialhub.platform.observability.ExternalCalls;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.io.TempDir;

/** Ejecutar programas locales: salida, errores, tiempo, interrupción y limpieza (con `sh` real; no corre en Windows). */
class SafeProcessUnitTest {

    private static final Path SH = Path.of("/bin/sh");
    private final SafeProcess process = new SafeProcess(ExternalCalls.unobserved());
    @TempDir Path dir;

    @BeforeEach
    void onlyWhereShExists() {
        Assumptions.assumeTrue(Files.isExecutable(SH));
    }

    private SafeProcess.Result sh(String script, Duration timeout) throws InterruptedException {
        return process.run("test", "sh", SH, List.of("-c", script), null, timeout);
    }

    private static Set<String> leftovers() throws IOException {
        try (Stream<Path> files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.map(p -> p.getFileName().toString()).filter(n -> n.startsWith("socialhub-proc-")).collect(Collectors.toSet());
        }
    }

    private static void waitUntilDead(long pid) throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            Optional<ProcessHandle> handle = ProcessHandle.of(pid);
            if (handle.isEmpty() || !handle.get().isAlive()) return;
            Thread.sleep(100);
        }
        throw new AssertionError("el proceso " + pid + " sigue vivo");
    }

    private long pidFrom(Path file) throws Exception {
        for (int i = 0; i < 50 && !(Files.isRegularFile(file) && Files.size(file) > 0); i++) Thread.sleep(50);
        return Long.parseLong(Files.readString(file).trim());
    }

    @Test
    void aSuccessfulRunReturnsItsOutput() throws Exception {
        SafeProcess.Result result = sh("echo hola; echo error >&2", Duration.ofSeconds(10));
        assertThat(result.ok()).isTrue();
        assertThat(result.exitCode()).isZero();
        assertThat(result.output()).isEqualTo("hola\nerror\n");
    }

    @Test
    void aNonZeroExitFailsWithItsCodeAndOutput() {
        assertThatThrownBy(() -> sh("echo boom; exit 3", Duration.ofSeconds(10))).isInstanceOfSatisfying(ProcessFailedException.class, e -> {
            assertThat(e).hasMessage("sh terminó con código 3");
            assertThat(e.exitCode()).isEqualTo(3);
            assertThat(e.output()).isEqualTo("boom\n");
        });
        assertThat(new SafeProcess.Result(1, "").ok()).isFalse();
    }

    @Test
    void aProgramThatCannotBeLaunchedFailsWithoutExitCode() {
        assertThatThrownBy(() -> process.run("test", "x", dir.resolve("no-existe"), List.of(), null, Duration.ofSeconds(5)))
                .isInstanceOfSatisfying(ProcessFailedException.class, e -> {
                    assertThat(e.getMessage()).startsWith("No se pudo ejecutar no-existe: ");
                    assertThat(e.exitCode()).isNull();
                    assertThat(e.output()).isEmpty();
                });
    }

    @Test
    void theWorkingDirectoryIsApplied() throws Exception {
        assertThat(process.run("test", "pwd", SH, List.of("-c", "pwd"), dir, Duration.ofSeconds(10)).output().trim())
                .isEqualTo(dir.toRealPath().toString());
    }

    @Test
    void standardInputIsEmptySoReadersDoNotHang() throws Exception {
        assertThat(sh("cat; echo fin", Duration.ofSeconds(10)).output()).isEqualTo("fin\n");
    }

    @Test
    void onlyTheLastFourThousandCharactersOfTheOutputAreKept() throws Exception {
        assertThat(sh("head -c 4000 /dev/zero | tr '\\0' a", Duration.ofSeconds(10)).output()).isEqualTo("a".repeat(4000));
        String big = sh("head -c 4001 /dev/zero | tr '\\0' a; printf END", Duration.ofSeconds(10)).output();
        assertThat(big).hasSize(4000).endsWith("aEND").startsWith("aaa");
        assertThat(sh("printf 'X'; head -c 3999 /dev/zero | tr '\\0' b", Duration.ofSeconds(10)).output()).isEqualTo("X" + "b".repeat(3999));
        assertThat(sh("printf 'X'; head -c 4000 /dev/zero | tr '\\0' b", Duration.ofSeconds(10)).output()).isEqualTo("b".repeat(4000));
    }

    @Test
    void theTemporaryOutputFileIsAlwaysDeleted() throws Exception {
        Set<String> before = leftovers();
        sh("echo x", Duration.ofSeconds(10));
        try {
            sh("exit 1", Duration.ofSeconds(10));
        } catch (ProcessFailedException expected) {
            // se espera
        }
        assertThat(leftovers()).isEqualTo(before);
    }

    @Test
    void whenTimeIsUpTheProcessAndItsChildrenAreKilled() throws Exception {
        Path pid = dir.resolve("pid");
        assertThatThrownBy(() -> sh("sleep 60 & echo $! > " + pid + "; wait", Duration.ofSeconds(1)))
                .isInstanceOfSatisfying(ProcessFailedException.class, e -> {
                    assertThat(e).hasMessage("sh no terminó en 1 s");
                    assertThat(e.exitCode()).isNull();
                });
        waitUntilDead(pidFrom(pid));
    }

    @Test
    void anInterruptedThreadStopsTheProcessAndKeepsTheInterruptFlag() throws Exception {
        Path pid = dir.resolve("pid");
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> sh("sleep 60 & echo $! > " + pid + "; wait", Duration.ofSeconds(30)))
                    .isInstanceOf(InterruptedException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void interruptingWhileItRunsKillsTheProcess() throws Exception {
        Path pid = dir.resolve("pid");
        java.util.concurrent.atomic.AtomicReference<Throwable> thrown = new java.util.concurrent.atomic.AtomicReference<>();
        Thread worker = new Thread(() -> {
            try {
                sh("sleep 60 & echo $! > " + pid + "; wait", Duration.ofSeconds(60));
            } catch (Throwable e) {
                thrown.set(e);
            }
        });
        worker.start();
        long child = pidFrom(pid);
        worker.interrupt();
        worker.join(10_000);
        assertThat(worker.isAlive()).isFalse();
        assertThat(thrown.get()).isInstanceOf(InterruptedException.class);
        waitUntilDead(child);
    }
}
