package com.socialhub.platform.diagnostics;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class UncaughtExceptionLoggerUnitTest {

    @Test
    void theMessageNamesTheThreadOrAQuestionMark() {
        assertThat(UncaughtExceptionLogger.describe(new Thread(() -> {}, "trabajador"), new RuntimeException()))
                .isEqualTo("Excepción no capturada en el hilo «trabajador»");
        assertThat(UncaughtExceptionLogger.describe(null, new RuntimeException()))
                .isEqualTo("Excepción no capturada en el hilo «?»");
    }

    @Test
    void anOutOfMemoryErrorAnywhereInTheCauseChainAddsTheMemoryFigures() {
        var error = new RuntimeException("envoltorio", new IllegalStateException(new OutOfMemoryError("heap")));
        String message = UncaughtExceptionLogger.describe(new Thread(() -> {}, "t"), error);
        assertThat(message).startsWith("Excepción no capturada en el hilo «t». Falta de memoria: en uso ")
                .contains(" MB de un máximo de ").endsWith("pesa gigas y contiene datos y claves)");
        long max = Runtime.getRuntime().maxMemory() / (1024 * 1024);
        assertThat(message).contains("de un máximo de " + max + " MB");
    }

    @Test
    void aSelfReferencingCauseDoesNotLoopForever() {
        var error = new RuntimeException("a") {
            @Override public synchronized Throwable getCause() { return this; }
        };
        assertThat(UncaughtExceptionLogger.describe(null, error)).doesNotContain("memoria");
    }

    @Test
    void theHandlerSendsTheDescriptionAndTheErrorToTheSink() {
        List<String> messages = new ArrayList<>();
        List<Throwable> errors = new ArrayList<>();
        var logger = new UncaughtExceptionLogger((m, e) -> { messages.add(m); errors.add(e); });
        var boom = new IllegalStateException("boom");
        logger.uncaughtException(new Thread(() -> {}, "hilo"), boom);
        assertThat(messages).containsExactly("Excepción no capturada en el hilo «hilo»");
        assertThat(errors).containsExactly(boom);
    }

    @Test
    void aFailingSinkNeverEscapes() {
        var logger = new UncaughtExceptionLogger((m, e) -> { throw new IllegalStateException("no se puede registrar"); });
        logger.uncaughtException(new Thread(() -> {}, "hilo"), new RuntimeException());
    }
}
