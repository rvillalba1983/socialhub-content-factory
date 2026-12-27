package com.socialhub.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.socialhub.platform.live.FactoryChanged;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class AppModeHolderUnitTest {

    @TempDir Path data;
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);

    @AfterEach
    void unhalt() {
        AppModeHolder.resume();
    }

    private AppModeHolder holder(AppMode fallback, boolean demo) {
        var properties = new SocialHubProperties(data.toString(), null, new SocialHubProperties.Demo(demo, false, 1000), fallback);
        return new AppModeHolder(new AppPaths(properties), properties, events);
    }

    @Test
    void withoutASavedModeTheDefaultOneIsUsed() {
        assertThat(holder(AppMode.REAL, true).selected()).isEqualTo(AppMode.REAL);
        assertThat(holder(AppMode.DEMO, true).selected()).isEqualTo(AppMode.DEMO);
    }

    @Test
    void theSavedModeWinsAndIsReadWithSpaces() throws Exception {
        Files.writeString(data.resolve("mode"), " DEMO\n");
        assertThat(holder(AppMode.REAL, true).selected()).isEqualTo(AppMode.DEMO);
    }

    @Test
    void anUnreadableSavedModeFallsBackToTheDefault() throws Exception {
        Files.writeString(data.resolve("mode"), "nada");
        assertThat(holder(AppMode.REAL, true).selected()).isEqualTo(AppMode.REAL);
        Files.delete(data.resolve("mode"));
        Files.createDirectory(data.resolve("mode"));
        assertThat(holder(AppMode.REAL, true).selected()).isEqualTo(AppMode.REAL);
    }

    @Test
    void demoFallsBackToRealWhenItIsDisabled() throws Exception {
        Files.writeString(data.resolve("mode"), "DEMO");
        AppModeHolder holder = holder(AppMode.DEMO, false);
        assertThat(holder.selected()).isEqualTo(AppMode.REAL);
        assertThat(holder.demoEnabled()).isFalse();
        assertThat(holder(AppMode.REAL, true).demoEnabled()).isTrue();
    }

    @Test
    void switchingSavesTheModePublishesAnEventAndKeepsNoLeftovers() throws Exception {
        AppModeHolder holder = holder(AppMode.REAL, true);
        assertThat(holder.switchTo(AppMode.DEMO)).isEqualTo(AppMode.DEMO);
        assertThat(Files.readString(data.resolve("mode"))).isEqualTo("DEMO");
        assertThat(data.resolve("mode.tmp")).doesNotExist();
        assertThat(holder.isDemo()).isTrue();
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(events).publishEvent(event.capture());
        assertThat(event.getValue()).isEqualTo(new FactoryChanged("mode", "DEMO"));
        assertThat(holder(AppMode.REAL, true).selected()).isEqualTo(AppMode.DEMO);
    }

    @Test
    void switchingToTheCurrentModeDoesNothing() {
        AppModeHolder holder = holder(AppMode.REAL, true);
        assertThat(holder.switchTo(AppMode.REAL)).isEqualTo(AppMode.REAL);
        verify(events, never()).publishEvent(org.mockito.ArgumentMatchers.any(Object.class));
        assertThat(data.resolve("mode")).doesNotExist();
    }

    @Test
    void demoCannotBeChosenWhenItIsDisabled() {
        AppModeHolder holder = holder(AppMode.REAL, false);
        assertThatThrownBy(() -> holder.switchTo(AppMode.DEMO)).isInstanceOf(DomainException.class)
                .hasMessage("El modo demo está desactivado en esta instalación.");
        assertThat(holder.selected()).isEqualTo(AppMode.REAL);
    }

    @Test
    void aFailedSaveStopsTheSwitch() throws Exception {
        AppModeHolder holder = holder(AppMode.REAL, true);
        Files.createDirectory(data.resolve("mode"));
        Files.writeString(data.resolve("mode").resolve("x"), "y");
        assertThatThrownBy(() -> holder.switchTo(AppMode.DEMO)).isInstanceOf(java.io.UncheckedIOException.class)
                .hasMessage("No se pudo guardar el modo");
        assertThat(holder.selected()).isEqualTo(AppMode.REAL);
    }

    @Test
    void aPinnedModeAppliesOnlyInsideTheCallAndRestoresThePreviousOne() {
        AppModeHolder holder = holder(AppMode.REAL, true);
        assertThat(holder.current()).isEqualTo(AppMode.REAL);
        String inside = AppModeHolder.callIn(AppMode.DEMO, () -> {
            assertThat(holder.current()).isEqualTo(AppMode.DEMO);
            assertThat(holder.isDemo()).isTrue();
            assertThat(holder.selected()).isEqualTo(AppMode.REAL);
            return AppModeHolder.callIn(AppMode.REAL, () -> holder.current().name() + "/" + AppModeHolder.callIn(AppMode.DEMO, () -> "x"));
        });
        assertThat(inside).isEqualTo("REAL/x");
        assertThat(holder.current()).isEqualTo(AppMode.REAL);
        assertThat(holder.isDemo()).isFalse();
        // sin fijar nada antes: al salir de la llamada el hilo vuelve a seguir el modo elegido
        AppModeHolder demo = holder(AppMode.DEMO, true);
        AppModeHolder.callIn(AppMode.REAL, () -> null);
        assertThat(demo.current()).isEqualTo(AppMode.DEMO);
        // Tras una excepción también se limpia
        assertThatThrownBy(() -> AppModeHolder.callIn(AppMode.DEMO, () -> { throw new IllegalStateException("x"); }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(holder.current()).isEqualTo(AppMode.REAL);
        // Dentro de un callIn anidado, al salir vuelve al anterior
        AppModeHolder.callIn(AppMode.DEMO, () -> {
            AppModeHolder.callIn(AppMode.REAL, () -> null);
            assertThat(holder.current()).isEqualTo(AppMode.DEMO);
            return null;
        });
    }

    @Test
    void backgroundWorkRunsInItsModeAndStopsWhileHalted() {
        AtomicReference<AppMode> seen = new AtomicReference<>();
        AppModeHolder holder = holder(AppMode.REAL, true);
        AppModeHolder.runIn(AppMode.DEMO, () -> seen.set(holder.current()));
        assertThat(seen.get()).isEqualTo(AppMode.DEMO);
        assertThat(AppModeHolder.haltedReason()).isNull();
        AppModeHolder.halt("restaurando");
        assertThat(AppModeHolder.haltedReason()).isEqualTo("restaurando");
        seen.set(null);
        AppModeHolder.runIn(AppMode.DEMO, () -> seen.set(AppMode.DEMO));
        assertThat(seen.get()).isNull();
        AppModeHolder.resume();
        assertThat(AppModeHolder.haltedReason()).isNull();
        AppModeHolder.runIn(AppMode.DEMO, () -> seen.set(AppMode.DEMO));
        assertThat(seen.get()).isEqualTo(AppMode.DEMO);
    }
}
