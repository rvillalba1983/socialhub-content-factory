package com.socialhub.tools.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.socialhub.production.TaskRun;
import com.socialhub.tools.LocalTools;
import com.socialhub.tools.domain.LocalTool;
import com.socialhub.tools.domain.ToolCheck;
import com.socialhub.tools.domain.ToolResult;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** La tarea CHECK_LOCAL_TOOLS: qué dice cuando funcionan todas y cuando falla alguna, sin Spring. */
class CheckLocalToolsExecutorUnitTest {

    private final List<String> logged = new ArrayList<>();
    private final TaskRun run = new TaskRun() {
        @Override public String taskId() { return "t1"; }
        @Override public String promotionId() { return null; }
        @Override public List<String> inputs() { return List.of(); }
        @Override public void log(String message) { logged.add(message); }
        @Override public void progress(double percent) { }
    };

    private static ToolResult result(boolean ok) {
        return new ToolResult(Mockito.mock(LocalTool.class), new ToolCheck(ok, ok ? "ok" : "mal"));
    }

    private CheckLocalToolsExecutor executorWith(ToolResult... results) {
        return new CheckLocalToolsExecutor(new LocalTools() {
            @Override
            public List<ToolResult> checkAll(Consumer<String> log) {
                log.accept("comprobando");
                return List.of(results);
            }
        });
    }

    @Test
    void describesItself() {
        CheckLocalToolsExecutor executor = executorWith();
        assertThat(executor.type()).isEqualTo("CHECK_LOCAL_TOOLS");
        assertThat(executor.agentName()).isEqualTo("Comprobaciones locales");
        assertThat(executor.timeout()).isEqualTo(Duration.ofMinutes(3));
    }

    @Test
    void whenEverythingWorksItCountsTheTools() throws Exception {
        assertThat(executorWith(result(true), result(true), result(true)).run(run)).isEqualTo("3 herramientas locales funcionan.");
        assertThat(logged).containsExactly("comprobando");
    }

    @Test
    void whenSomeFailTheErrorSaysHowMany() {
        assertThatThrownBy(() -> executorWith(result(true), result(false), result(false)).run(run))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("2 de 3 herramientas no funcionan. Mira la armería.");
    }
}
