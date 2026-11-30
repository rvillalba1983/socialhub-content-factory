package com.socialhub.drive.adapter.in.scheduling;

import com.socialhub.drive.LatidoCheck;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * El reloj de la comprobación de los latidos: cada 5 min. Apagado hasta que se reactiven las tareas programadas
 * (socialhub.latidos.enabled=true), para no avisar cada noche mientras están paradas.
 */
@Component
@ConditionalOnProperty(name = "socialhub.latidos.enabled", havingValue = "true", matchIfMissing = false)
@RequiredArgsConstructor
class LatidoSchedule {

    private final LatidoCheck latidos;

    @Scheduled(initialDelayString = "${socialhub.latidos.check-initial-delay-millis:20000}",
               fixedDelayString = "${socialhub.latidos.check-millis:300000}")
    void check() { latidos.check(); }
}
