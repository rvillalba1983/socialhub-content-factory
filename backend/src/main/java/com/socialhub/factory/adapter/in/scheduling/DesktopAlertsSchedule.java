package com.socialhub.factory.adapter.in.scheduling;

import com.socialhub.factory.DesktopAlerts;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** El reloj de los avisos de Windows: cada minuto. */
@Component
@RequiredArgsConstructor
class DesktopAlertsSchedule {

    private final DesktopAlerts alerts;

    @Scheduled(initialDelayString = "${socialhub.desktop-alerts.initial-delay-millis:20000}",
               fixedDelayString = "${socialhub.desktop-alerts.millis:60000}")
    void notifyNew() { alerts.notifyNew(); }
}
