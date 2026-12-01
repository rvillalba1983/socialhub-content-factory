package com.socialhub.settings.application;

import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.settings.NoticeSettings;
import com.socialhub.settings.domain.SettingStore;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
class NoticeSettingsService implements NoticeSettings {

    private final SettingStore store;
    private final ApplicationEventPublisher events;

    @Override
    public boolean desktopAlertsEnabled() {
        // Solo un «false» explícito lo desactiva: sin valor o con algo ilegible, sigue activado (valor por defecto)
        return !store.get(SettingStore.DESKTOP_ALERTS_ENABLED).map(v -> v.strip().equalsIgnoreCase("false")).orElse(false);
    }

    @Override
    public View view() { return new View(desktopAlertsEnabled()); }

    @Override
    public View update(boolean desktopAlertsEnabled) {
        store.put(SettingStore.DESKTOP_ALERTS_ENABLED, Boolean.toString(desktopAlertsEnabled));
        events.publishEvent(new FactoryChanged("settings", null));
        return view();
    }
}
