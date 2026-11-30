package com.socialhub.ai.application;

import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.production.ProductionAiTasks;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Autonomía (fase 8): un encargo a Claude que falla se reintenta solo, sin pulsar «Reintentar», hasta el tercer
 * intento (que sube un nivel de modelo, como el reintento a mano). Espera {@link #WAIT} desde el fallo para no
 * gastar intentos seguidos por un problema pasajero.
 * <p>
 * Los encargos de publicación (Chrome en el PC) no se reintentan aquí: de eso se encarga el motor de publicación,
 * que sigue por otra vía. Lo que pide ayuda a Raúl tampoco: eso no es un fallo.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class AiAutoRetry {

    static final Duration WAIT = Duration.ofMinutes(30);

    private final ProductionAiTasks production;
    private final Clock clock;

    /**
     * Solo se reintentan solos los encargos que SocialHub puede volver a poner en cola sin preguntar a Raúl. Un borrado
     * fallido en Publer no: se queda como «bórrala allí a mano» (decisión 66), porque una entrada nueva a la misma hora
     * podría ser la que borrara (decisión 80).
     */
    static boolean retriedBySocialHub(AiRequestType type) {
        return !type.automatic() && type != AiRequestType.PUBLER_CANCEL;
    }

    /** @return cuántos encargos se han vuelto a poner en cola */
    int retryDue() {
        Instant now = clock.instant();
        int n = 0;
        for (var task : production.retryableAiTasks()) {
            AiRequestType type = AiRequestType.ofTaskType(task.type()).orElse(null);
            if (type == null || !retriedBySocialHub(type)) continue;
            if (now.isBefore(task.failedAt().plus(WAIT))) continue;
            try {
                production.autoRetry(task.id());
                log.info("Encargo {} ({}) reintentado solo", task.id(), type);
                n++;
            } catch (RuntimeException e) {
                log.warn("No se pudo reintentar {}: {}", task.id(), e.getMessage());
            }
        }
        return n;
    }
}
