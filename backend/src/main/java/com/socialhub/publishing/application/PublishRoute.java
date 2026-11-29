package com.socialhub.publishing.application;

import com.socialhub.publishing.PublishRouteId;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublishJob;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Una vía de publicación (Publer, Publora o API oficial). El motor las prueba por orden; cada vía dice si está
 * configurada, hasta cuándo sirve y qué ha pasado al intentar programar.
 */
public interface PublishRoute {

    /** Resultado de un intento. */
    sealed interface Outcome {
        /** Programada en la vía. */
        record Scheduled(@Nullable String externalId, @Nullable String url) implements Outcome {}
        /** Espera un encargo a Claude: el resultado llega después. */
        record Pending(String taskId) implements Outcome {}
        /** Ya está publicada (solo al comprobar). */
        record Published(@Nullable String externalId, @Nullable String url, @Nullable String warning) implements Outcome {
            public Published(@Nullable String externalId, @Nullable String url) { this(externalId, url, null); }
        }
        record Failed(String reason) implements Outcome {}
        /**
         * La vía no puede programarla todavía y no hay que seguir con otra (falta un dato de la marca o el plan de la vía
         * está al límite): la publicación queda retenida con este motivo y se vuelve a probar sola.
         */
        record Held(String reason) implements Outcome {}
        /** Al comprobar: aún no se sabe (la vía sigue publicando). Se vuelve a mirar más tarde. */
        record NotYet(String reason) implements Outcome {}
        /** Al publicar la propia vía: no se sabe si llegó a publicarse (tiempo agotado). No se reintenta ni se cambia de vía. */
        record Doubt(String reason) implements Outcome {}
    }

    PublishRouteId id();

    /** Está lista para usarse (por ejemplo, tiene su clave). */
    boolean configured();

    /** Último momento en que tiene sentido seguir con esta vía para una publicación a esa hora. */
    Instant lastMoment(Instant scheduledAt);

    /** La vía sirve para esta publicación (por ejemplo, la API oficial solo es de Instagram). Si no, se salta sin ruido. */
    default boolean applies(Publication publication) { return true; }

    /** Último momento para esta publicación (por defecto, el de su hora). */
    default Instant lastMoment(Publication publication) { return lastMoment(publication.scheduledAt()); }

    /**
     * El corte previo: el último momento en que, si algo falla, la publicación aún puede seguir por Publer (que necesita
     * 8 h y una pasada de Claude con Chrome). Pasado ese momento se comprueba todo y, si algo falla, ya solo queda el aviso.
     */
    default Instant cutoff(Publication publication) { return lastMoment(publication); }

    /**
     * Comprueba, en el corte previo, que todo está listo para publicar a la hora (clave, cuenta, archivos y, si hacen
     * falta, enlaces ya llegados y verificados). {@code Scheduled} si todo está bien; {@code Failed} con el motivo si no.
     */
    default Outcome preflight(Publication publication, PublishJob job, Instant now) { return new Outcome.Scheduled(null, null); }

    /**
     * La vía no programa: SocialHub la publica él mismo a la hora. El motor llama a {@link #publish} cuando llega y deja
     * antes una marca en la tarea para no repetirla si hay duda.
     */
    default boolean publishesAtTime() { return false; }

    /** Publica ya. Devuelve {@code Published} (con el identificador de la vía; el enlace, si ya se tiene), {@code Failed} (seguro que no se publicó) o {@code Doubt}. */
    default Outcome publish(Publication publication, PublishJob job, Instant now) { return new Outcome.Failed("la vía no publica por sí misma"); }

    /** La publicación deja la vía (publicada, descartada o fallida): se borra lo que la vía preparó. */
    default void cleanup(Publication publication) {}

    /** Intenta programarla. Solo se llama si está configurada y antes de {@link #lastMoment}. */
    Outcome schedule(Publication publication, PublishJob job, Instant now);

    /**
     * Comprueba si ya está publicada. Vacío: la comprueba Claude (en Publer o en la red), que es lo que hacen las vías
     * sin API.
     */
    default Optional<Outcome> check(Publication publication, PublishJob job, Instant now) { return Optional.empty(); }

    /**
     * Quita de la vía lo que programó SocialHub (Raúl la ha sacado de «Programada»).
     *
     * @return {@code true} si la ha quitado; {@code false} si hay que quitarla a mano
     */
    default boolean unschedule(Publication publication, PublishJob job) { return false; }

    /**
     * Raúl la ha sacado de «Programada» cuando la vía aún no la había programado (un encargo a Claude en cola o en Drive): se
     * retira ese encargo para que nadie la programe después.
     */
    default void withdrawPending(Publication publication, PublishJob job) {}

    /**
     * Raúl la ha sacado de «Programada» y la vía no puede quitarla por sí misma ({@link #unschedule} devolvió {@code false}): la
     * vía pide que se quite con un encargo (en Publer, a Claude con Chrome). Solo se llama si la vía llegó a programarla.
     *
     * @return {@code true} si ha quedado pedido; {@code false} si hay que quitarla a mano
     */
    default boolean requestRemoval(Publication publication, PublishJob job) { return false; }
}
