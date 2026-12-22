package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiTypeHandler;
import com.socialhub.ai.domain.AiRequestType;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/** El registro de manejadores por tipo, que se construye la primera vez que se usa. */
@SuppressWarnings("unchecked")
class AiHandlersUnitTest {

    private final ObjectProvider<AiTypeHandler> provider = mock(ObjectProvider.class);

    private static AiTypeHandler handler(AiRequestType type) {
        AiTypeHandler h = mock(AiTypeHandler.class);
        when(h.type()).thenReturn(type);
        return h;
    }

    @Test
    void findsTheHandlerOfEachType() {
        AiTypeHandler captions = handler(AiRequestType.CAPTIONS);
        AiTypeHandler research = handler(AiRequestType.RESEARCH);
        when(provider.orderedStream()).thenAnswer(i -> Stream.of(captions, research));
        AiHandlers handlers = new AiHandlers(provider);
        assertThat(handlers.of(AiRequestType.CAPTIONS)).containsSame(captions);
        assertThat(handlers.of(AiRequestType.RESEARCH)).containsSame(research);
        assertThat(handlers.of(AiRequestType.WEEKLY_SPEC)).isEmpty();
    }

    @Test
    void theRegistryIsBuiltOnlyOnce() {
        when(provider.orderedStream()).thenAnswer(i -> Stream.of(handler(AiRequestType.CAPTIONS)));
        AiHandlers handlers = new AiHandlers(provider);
        handlers.of(AiRequestType.CAPTIONS);
        handlers.of(AiRequestType.RESEARCH);
        verify(provider, times(1)).orderedStream();
    }

    @Test
    void nothingIsLookedUpUntilItIsNeeded() {
        new AiHandlers(provider);
        verify(provider, times(0)).orderedStream();
    }

    @Test
    void twoHandlersForTheSameTypeAreRejected() {
        when(provider.orderedStream()).thenAnswer(i -> Stream.of(handler(AiRequestType.CAPTIONS), handler(AiRequestType.CAPTIONS)));
        AiHandlers handlers = new AiHandlers(provider);
        assertThatThrownBy(() -> handlers.of(AiRequestType.CAPTIONS)).isInstanceOf(IllegalStateException.class)
                .hasMessage("Dos manejadores para CAPTIONS");
    }
}
