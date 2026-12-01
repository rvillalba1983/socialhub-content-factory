package com.socialhub.factory.domain;

import org.jspecify.annotations.Nullable;

/**
 * Algo que necesita la atención de Raúl, de cualquier parte de la fábrica. {@code targetId} es la tarea, la estación,
 * el elemento de la armería o la publicación, según {@code targetType}.
 *
 * @param action botón del aviso, si lo tiene
 */
public record FactoryAlert(Kind kind, TargetType targetType, String targetId, String stationId, String title, String detail,
                           @Nullable Action action) {

    public enum Kind { FAILED, BLOCKED }

    public enum TargetType { TASK, STATION, ARMORY, PUBLICATION }

    /** Pasa ya a Publora las publicaciones retenidas por el límite de esa cuenta de Publer. */
    public record Action(String label, String accountName, String platform) {}

    public FactoryAlert(Kind kind, TargetType targetType, String targetId, String stationId, String title, String detail) {
        this(kind, targetType, targetId, stationId, title, detail, null);
    }

    /**
     * Qué aviso es, para avisar de él una sola vez aunque siga pendiente: el tipo, el elemento y el título. No entran el
     * detalle ni el botón, que pueden cambiar sin que sea otro aviso. En las cuentas de Publer llenas el título lleva el
     * número de publicaciones en espera, que cambia: ahí solo cuenta la parte anterior a los dos puntos (la cuenta).
     */
    public String identity() {
        String stable = targetType == TargetType.STATION ? title.split(":", 2)[0] : title;
        return kind + "|" + targetType + "|" + targetId + "|" + stable;
    }
}
