package com.socialhub.factory.application;

import com.socialhub.factory.DesktopAlerts;
import com.socialhub.factory.FactoryAttention;
import com.socialhub.factory.domain.DesktopNotice;
import com.socialhub.factory.domain.FactoryAlert;
import com.socialhub.factory.domain.NotifiedAlerts;
import com.socialhub.platform.AppMode;
import com.socialhub.platform.AppModeHolder;
import com.socialhub.platform.desktop.DesktopNotifier;
import com.socialhub.production.ProductionQueries;
import com.socialhub.settings.NoticeSettings;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Lee lo mismo que la vista de la fábrica ({@link FactoryAttention}) y avisa de lo que no haya avisado ya. Va en modo real
 * y solo si el interruptor está activado y hay dónde mostrar el globo: si no, ni siquiera consulta (el reloj pasa cada
 * minuto).
 */
@Slf4j
@Service
@RequiredArgsConstructor
class DesktopAlertsService implements DesktopAlerts {

    private final FactoryAttention attention;
    private final ProductionQueries production;
    private final DesktopNotifier notifier;
    private final NotifiedAlerts notified;
    private final NoticeSettings settings;
    private final AppModeHolder mode;

    @Override
    public void notifyNew() {
        try {
            if (mode.selected() != AppMode.REAL || !settings.desktopAlertsEnabled() || !notifier.available()) return;
            AppModeHolder.runIn(AppMode.REAL, this::round);
        } catch (RuntimeException e) {
            log.warn("Avisos de Windows omitidos: {}", e.toString());
        }
    }

    private void round() {
        List<FactoryAlert> alerts = attention.attention(production.alertsOf(production.overview())).alerts();
        Map<String, FactoryAlert> current = new LinkedHashMap<>();
        for (FactoryAlert alert : alerts) current.putIfAbsent(alert.identity(), alert);
        Set<String> known = notified.keys();
        List<String> freshKeys = new ArrayList<>();
        List<FactoryAlert> fresh = new ArrayList<>();
        current.forEach((key, alert) -> {
            if (!known.contains(key)) {
                freshKeys.add(key);
                fresh.add(alert);
            }
        });
        for (DesktopNotice notice : DesktopNotice.of(fresh)) {
            try {
                notifier.show(notice.title(), notice.message());
            } catch (RuntimeException e) {
                // Un globo que no sale no tumba la ronda ni se repite cada minuto: se da por avisado
                log.debug("No se pudo mostrar el aviso de Windows: {}", e.toString());
            }
        }
        if (!freshKeys.isEmpty()) notified.add(freshKeys);
        // Lo que ya no está en «Necesita atención» se olvida: si vuelve a pasar, avisará otra vez
        if (known.stream().anyMatch(key -> !current.containsKey(key))) notified.retainOnly(current.keySet());
    }
}
