package com.socialhub.settings.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.settings.AudioSettings;
import com.socialhub.settings.NoticeSettings;
import com.socialhub.settings.domain.SettingStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ApplicationEventPublisher;

/** Los ajustes de la carpeta de audio de Litoques y de los avisos de escritorio, sin Spring. */
class SettingsServicesUnitTest {

    private final SettingStore store = mock(SettingStore.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final AudioSettingsService audio = new AudioSettingsService(store, events);
    private final NoticeSettingsService notices = new NoticeSettingsService(store, events);

    private void stored(String key, String value) {
        when(store.get(key)).thenReturn(Optional.ofNullable(value));
    }

    // ------------------------------------------------------------- audio

    @Test
    void theAudioFolderIsEmptyWhenNothingOrOnlyBlanksAreStored(@TempDir Path folder) {
        assertThat(audio.litoquesFolder()).isEmpty();
        stored(SettingStore.LITOQUES_AUDIO_FOLDER, "   ");
        assertThat(audio.litoquesFolder()).isEmpty();
        stored(SettingStore.LITOQUES_AUDIO_FOLDER, "");
        assertThat(audio.litoquesFolder()).isEmpty();
        stored(SettingStore.LITOQUES_AUDIO_FOLDER, "  " + folder + "  ");
        assertThat(audio.litoquesFolder()).contains(folder);
    }

    @Test
    void anInvalidStoredPathIsTreatedAsNoFolder() {
        stored(SettingStore.LITOQUES_AUDIO_FOLDER, "a\u0000b");
        assertThat(audio.litoquesFolder()).isEmpty();
        assertThat(audio.view()).isEqualTo(new AudioSettings.View(null, false));
    }

    @Test
    void theViewSaysWhetherTheFolderExistsNow(@TempDir Path folder) throws Exception {
        stored(SettingStore.LITOQUES_AUDIO_FOLDER, folder.toString());
        assertThat(audio.view()).isEqualTo(new AudioSettings.View(folder.toString(), true));
        Path file = Files.writeString(folder.resolve("archivo"), "x");
        stored(SettingStore.LITOQUES_AUDIO_FOLDER, file.toString());
        assertThat(audio.view()).isEqualTo(new AudioSettings.View(file.toString(), false));
        stored(SettingStore.LITOQUES_AUDIO_FOLDER, folder.resolve("no-existe").toString());
        assertThat(audio.view().available()).isFalse();
    }

    @Test
    void updatingStoresTheStrippedPathAndAnnouncesTheChange(@TempDir Path folder) {
        stored(SettingStore.LITOQUES_AUDIO_FOLDER, folder.toString());
        AudioSettings.View view = audio.update("  " + folder + "  ");
        verify(store).put(SettingStore.LITOQUES_AUDIO_FOLDER, folder.toString());
        verify(events).publishEvent(new FactoryChanged("settings", null));
        assertThat(view).isEqualTo(new AudioSettings.View(folder.toString(), true));
    }

    @Test
    void anEmptyOrMissingFolderRemovesTheSetting() {
        audio.update(null);
        audio.update("   ");
        verify(store, org.mockito.Mockito.times(2)).put(SettingStore.LITOQUES_AUDIO_FOLDER, "");
    }

    @Test
    void thePathLengthLimitIsExact(@TempDir Path folder) {
        String base = folder.toString();
        String ok = base + "/" + "a".repeat(AudioSettingsService.MAX_LENGTH - base.length() - 1);
        assertThat(ok).hasSize(AudioSettingsService.MAX_LENGTH);
        audio.update(ok);
        verify(store).put(SettingStore.LITOQUES_AUDIO_FOLDER, ok);
        assertThatThrownBy(() -> audio.update(ok + "a")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("La ruta de la carpeta de audio supera los 500 caracteres");
    }

    @Test
    void anInvalidOrRelativePathIsRejectedBeforeSavingAnything() {
        assertThatThrownBy(() -> audio.update("a\u0000b")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("La ruta de la carpeta de audio no es válida: a\u0000b");
        assertThatThrownBy(() -> audio.update("Audio/Litoques")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("tiene que ser una ruta completa").hasMessageContaining("«Audio/Litoques»");
        verify(store, never()).put(any(), any());
        verify(events, never()).publishEvent(any(Object.class));
    }

    // ------------------------------------------------------------- avisos

    @Test
    void desktopAlertsAreOnUnlessExplicitlyTurnedOff() {
        assertThat(notices.desktopAlertsEnabled()).isTrue();
        stored(SettingStore.DESKTOP_ALERTS_ENABLED, "true");
        assertThat(notices.desktopAlertsEnabled()).isTrue();
        stored(SettingStore.DESKTOP_ALERTS_ENABLED, "algo raro");
        assertThat(notices.desktopAlertsEnabled()).isTrue();
        stored(SettingStore.DESKTOP_ALERTS_ENABLED, "false");
        assertThat(notices.desktopAlertsEnabled()).isFalse();
        stored(SettingStore.DESKTOP_ALERTS_ENABLED, "  FALSE ");
        assertThat(notices.desktopAlertsEnabled()).isFalse();
        assertThat(notices.view()).isEqualTo(new NoticeSettings.View(false));
    }

    @Test
    void updatingTheAlertsStoresTheValueAndAnnouncesTheChange() {
        stored(SettingStore.DESKTOP_ALERTS_ENABLED, "false");
        assertThat(notices.update(false)).isEqualTo(new NoticeSettings.View(false));
        verify(store).put(SettingStore.DESKTOP_ALERTS_ENABLED, "false");
        stored(SettingStore.DESKTOP_ALERTS_ENABLED, "true");
        assertThat(notices.update(true)).isEqualTo(new NoticeSettings.View(true));
        verify(store).put(SettingStore.DESKTOP_ALERTS_ENABLED, "true");
        verify(events, org.mockito.Mockito.times(2)).publishEvent(new FactoryChanged("settings", null));
    }
}
