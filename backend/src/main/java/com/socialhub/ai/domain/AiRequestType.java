package com.socialhub.ai.domain;

import java.util.Arrays;
import java.util.Optional;

/** Tipos de encargo a Claude, con la estación donde aparecen y su modelo por defecto. */
public enum AiRequestType {
    WEEKLY_SPEC("spec.json por lotes", "gen", "socialhub.weekly-spec"),
    CAPTIONS("Textos y hashtags", "gen", "socialhub.captions"),
    WEEKLY_BALANCE("Balance semanal", "ana", "socialhub.weekly-balance"),
    RESEARCH("Investigación", "inv", "socialhub.research"),
    QUALITY_REVIEW("Revisión de calidad", "rev", "socialhub.quality-review"),
    WEEKLY_PROPOSALS("Propuestas de la semana", "est", "socialhub.weekly-proposals"),
    PUBLER_SCHEDULE("Programar en Publer", "prog", "socialhub.publer-schedule", true),
    /**
     * Borrar en Publer la entrada de una publicación cancelada en SocialHub (decisión 66). Lo hace Claude con Chrome en el PC, como
     * «Programar en Publer». No es automático (no se encarga a mano) y no cuenta en el límite diario (decisión 78).
     */
    PUBLER_CANCEL("Cancelar en Publer", "prog", "socialhub.publer-cancel", true, false),
    PUBLISH_CHECK("Comprobar publicación", "pub", "socialhub.publish-check", true),
    CALENDAR_READ("Leer calendario de Publer y la red", "prog", "socialhub.calendar-read", true),
    METRICS_READ("Leer métricas", "ana", "socialhub.metrics-read", true),
    /** Lo hace Claude en la nube (conector de Drive), pero lo encarga SocialHub y no cuenta en el límite diario. */
    PUBLIC_LINK("Enlaces públicos de imágenes", "prog", "socialhub.public-link", false, true),
    /** Lo pide Raúl desde la ficha de la marca (cuelga de una promoción suya): paleta y plantillas SVG que luego aprueba. */
    BRAND_KIT("Kit de marca", "gen", "socialhub.brand-kit");

    private final String label;
    private final String stationId;
    private final String contractType;
    private final boolean onPc;
    private final boolean automatic;

    AiRequestType(String label, String stationId, String contractType) {
        this(label, stationId, contractType, false);
    }

    AiRequestType(String label, String stationId, String contractType, boolean onPc) {
        this(label, stationId, contractType, onPc, onPc);
    }

    AiRequestType(String label, String stationId, String contractType, boolean onPc, boolean automatic) {
        this.label = label;
        this.stationId = stationId;
        this.contractType = contractType;
        this.onPc = onPc;
        this.automatic = automatic;
    }

    /** Tiene «deadline» (hora límite del contrato). */
    public boolean hasDeadline() { return this == PUBLER_SCHEDULE || this == PUBLIC_LINK || this == PUBLER_CANCEL; }

    /**
     * Si Claude pide ayuda (needs_human) el módulo que lo encargó también se entera, como en un fallo: «Cancelar en Publer» tiene
     * que dejar el aviso «bórrala allí a mano» con el motivo aunque Raúl pueda contestar después.
     */
    public boolean reportsHelp() { return automatic || this == PUBLER_CANCEL; }

    /** El encargo no lleva el título de trabajo de la tarea (la publicación a Publer: lo que sale en la red es solo su texto). */
    public boolean hidesWorkTitle() { return this == PUBLER_SCHEDULE; }

    /** Su urgencia depende de lo cerca que salga una publicación: spec, textos y revisión de calidad. */
    public boolean dependsOnPublications() { return this == WEEKLY_SPEC || this == CAPTIONS || this == QUALITY_REVIEW; }

    /** Puede volverse urgente con el tiempo: tiene «deadline» o depende de una publicación que se acerca. */
    public boolean urgencyCanRise() { return hasDeadline() || dependsOnPublications(); }

    /** Lo encarga SocialHub, no Raúl, y no cuenta en el límite diario: tiene hora fija y no puede esperar. */
    public boolean automatic() { return automatic; }

    /** Cuenta en el límite diario de encargos. No lo automático ni borrar en Publer (decisión 78): quitar una publicación no se deja para mañana. */
    public boolean countsInDailyLimit() { return !automatic && this != PUBLER_CANCEL; }

    /**
     * Lo hace Claude con Chrome en el PC de Raúl (va a «para-claude-pc»). Lo crea SocialHub al publicar, no Raúl, y no
     * cuenta en el límite diario: tiene hora fija y no puede esperar.
     */
    public boolean onPc() { return onPc; }

    public String label() { return label; }

    public String stationId() { return stationId; }

    /** Tipo en el encargo que lee Claude («type» del contrato). */
    public String contractType() { return contractType; }

    /** Tipo de la tarea en SocialHub. */
    public String taskType() { return "AI_" + name(); }

    public static Optional<AiRequestType> ofTaskType(String taskType) {
        return Arrays.stream(values()).filter(t -> t.taskType().equals(taskType)).findFirst();
    }
}
