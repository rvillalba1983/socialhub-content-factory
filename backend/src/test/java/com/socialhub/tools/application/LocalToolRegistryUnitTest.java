package com.socialhub.tools.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.armory.ArmoryRegistry;
import com.socialhub.tools.domain.LocalTool;
import com.socialhub.tools.domain.ToolCheck;
import com.socialhub.tools.domain.ToolResult;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class LocalToolRegistryUnitTest {

    private final ArmoryRegistry armory = mock(ArmoryRegistry.class);

    private static LocalTool tool(String id, ToolCheck check) throws InterruptedException {
        LocalTool tool = mock(LocalTool.class);
        when(tool.id()).thenReturn(id);
        when(tool.name()).thenReturn("Nombre " + id);
        when(tool.description()).thenReturn("Desc " + id);
        when(tool.license()).thenReturn("MIT");
        when(tool.capabilities()).thenReturn(List.of("c-" + id));
        when(tool.check()).thenReturn(check);
        return tool;
    }

    @Test
    void everyToolIsCheckedRegisteredInTheArmoryAndLogged() throws Exception {
        var good = tool("a", new ToolCheck(true, "v1"));
        var bad = tool("b", new ToolCheck(false, "no está"));
        var registry = new LocalToolRegistry(List.of(good, bad), armory);
        List<String> log = new ArrayList<>();

        List<ToolResult> results = registry.checkAll(log::add);

        assertThat(results).containsExactly(new ToolResult(good, new ToolCheck(true, "v1")), new ToolResult(bad, new ToolCheck(false, "no está")));
        verify(armory).registerLocalTool("a", "Nombre a", "Desc a", true, "v1 · MIT", List.of("c-a"));
        verify(armory).registerLocalTool("b", "Nombre b", "Desc b", false, "no está · MIT", List.of("c-b"));
        assertThat(log).containsExactly("OK · Nombre a: v1", "Error · Nombre b: no está");
    }

    @Test
    void anInterruptedThreadStopsBeforeCheckingAnything() throws Exception {
        var registry = new LocalToolRegistry(List.of(tool("a", new ToolCheck(true, "v1"))), armory);
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> registry.checkAll(m -> {})).isInstanceOf(InterruptedException.class);
        } finally {
            Thread.interrupted();
        }
        org.mockito.Mockito.verifyNoInteractions(armory);
    }
}
