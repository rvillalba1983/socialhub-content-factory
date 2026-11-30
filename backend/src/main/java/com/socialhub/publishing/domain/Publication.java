package com.socialhub.publishing.domain;

import com.socialhub.platform.DomainException;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Objects;
import lombok.Builder;
import lombok.Getter;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;
import org.jspecify.annotations.Nullable;

/** Una publicación de una promoción. Su estado solo cambia por transiciones permitidas. */
@AggregateRoot
@Getter
public final class Publication {

    @Identity
    private final String id;
    private final String promotionId;
    private Platform platform;
    private String type;
    private String title;
    private LocalDate scheduledOn;
    private LocalTime scheduledTime;
    private String timezone;
    private PublicationStatus status;
    private String route;
    private @Nullable String flag;
    private @Nullable String note;
    private @Nullable String caption;
    private @Nullable String hashtags;
    /** Última propuesta de Claude, hasta que Raúl la corrige o la descarta. */
    private @Nullable String aiCaption;
    private @Nullable String aiHashtags;
    /** El texto de Raúl que sustituyó un texto pedido a mano a Claude, para poder recuperarlo. */
    private @Nullable String previousCaption;
    private @Nullable String previousHashtags;
    /** Sonido pedido (decisión 23); por defecto, sin sonido. */
    private PublicationSound sound;
    private @Nullable String externalId;
    private @Nullable String confirmation;
    private @Nullable Instant publishedAt;
    private final boolean demo;
    private final long version;
    /** Cambios de estado y de fecha que aún no están en el historial; quien guarda la publicación los escribe. */
    private final List<StatusChange> pendingChanges = new ArrayList<>();

    @Builder
    public Publication(String id, String promotionId, Platform platform, String type, String title,
                       LocalDate scheduledOn, LocalTime scheduledTime, @Nullable String timezone,
                       PublicationStatus status, @Nullable String route, @Nullable String flag, @Nullable String note,
                       @Nullable String externalId, @Nullable String confirmation, @Nullable Instant publishedAt,
                       boolean demo, long version, @Nullable String caption, @Nullable String hashtags,
                       @Nullable String aiCaption, @Nullable String aiHashtags, @Nullable String previousCaption,
                       @Nullable String previousHashtags, @Nullable PublicationSound sound) {
        this.id = Objects.requireNonNull(id);
        this.promotionId = Objects.requireNonNull(promotionId);
        this.platform = Objects.requireNonNull(platform);
        this.type = Objects.requireNonNull(type);
        this.title = Objects.requireNonNull(title);
        this.scheduledOn = Objects.requireNonNull(scheduledOn);
        this.scheduledTime = Objects.requireNonNull(scheduledTime);
        this.timezone = timezone == null ? "Europe/Madrid" : timezone;
        this.status = Objects.requireNonNull(status);
        this.route = route == null ? "Publer" : route;
        this.flag = flag;
        this.note = note;
        this.externalId = externalId;
        this.confirmation = confirmation;
        this.publishedAt = publishedAt;
        this.demo = demo;
        this.version = version;
        this.caption = caption;
        this.hashtags = hashtags;
        this.aiCaption = aiCaption;
        this.aiHashtags = aiHashtags;
        this.previousCaption = previousCaption;
        this.previousHashtags = previousHashtags;
        this.sound = sound == null ? PublicationSound.NONE : sound;
        if (status == PublicationStatus.PUBLISHED && (confirmation == null || confirmation.isBlank())) {
            throw new IllegalArgumentException("Una publicación publicada necesita confirmación");
        }
    }

    /** Estados que solo pone SocialHub al publicar, nunca a mano. */
    private static final Set<PublicationStatus> AUTOMATIC =
            Set.of(PublicationStatus.PUBLISHING, PublicationStatus.PUBLISHED, PublicationStatus.PUBLISH_ERROR);

    /** Estados con los que se puede dar de alta una publicación: antes de la revisión. */
    /** Quién cambia el estado: Raúl (a mano), SocialHub (al programar y publicar) o Claude (al aprobar una revisión). */
    public static final String ACTOR_RAUL = "Raúl";
    public static final String ACTOR_SOCIALHUB = "SocialHub";
    public static final String ACTOR_CLAUDE = "Claude";

    /** Un cambio de estado (o de fecha, con el mismo estado) para el historial. {@code at} es null hasta guardarse. */
    public record StatusChange(@Nullable Instant at, @Nullable PublicationStatus from, PublicationStatus to, String actor,
                               @Nullable String reason) {}

    public static final Set<PublicationStatus> INITIAL = Set.of(PublicationStatus.IDEA, PublicationStatus.PROPOSAL,
            PublicationStatus.IN_PRODUCTION, PublicationStatus.DRAFT);

    /** Datos editables de una publicación. */
    public record Details(Platform platform, String type, String title, LocalDate scheduledOn, LocalTime scheduledTime,
                          String timezone, String route, @Nullable String note, @Nullable String caption,
                          @Nullable String hashtags) {
        public Details {
            Objects.requireNonNull(platform);
            if (type.isBlank()) throw new IllegalArgumentException("Falta el tipo de publicación");
            if (title.isBlank()) throw new IllegalArgumentException("Falta el título");
            try {
                ZoneId.of(timezone);
            } catch (DateTimeException e) {
                throw new IllegalArgumentException("Zona horaria no válida: " + timezone);
            }
            if (route.isBlank()) throw new IllegalArgumentException("Falta la vía de publicación");
        }
    }

    /** Alta de una publicación nueva desde la app. */
    public static Publication create(String id, String promotionId, Details details, PublicationStatus status,
                                     boolean demo) {
        if (!INITIAL.contains(status)) {
            throw new IllegalArgumentException("Una publicación nueva empieza como idea, propuesta, en producción o borrador.");
        }
        Publication created = new Publication(id, promotionId, details.platform(), details.type().strip(), details.title().strip(),
                details.scheduledOn(), details.scheduledTime(), details.timezone(), status, details.route().strip(), null,
                blankToNull(details.note()), null, null, null, demo, 0, blankToNull(details.caption()),
                blankToNull(details.hashtags()), null, null, null, null, null);
        created.record(null, status, ACTOR_RAUL, "Alta");
        return created;
    }

    /** Fecha y hora de publicación en su zona horaria. */
    public Instant scheduledAt() {
        return scheduledOn.atTime(scheduledTime).atZone(ZoneId.of(timezone)).toInstant();
    }

    /** Raúl cambió un texto que propuso Claude: lo que proponía y lo que quedó. */
    public record TextCorrection(@Nullable String beforeCaption, @Nullable String afterCaption,
                                 @Nullable String beforeHashtags, @Nullable String afterHashtags) {}

    /**
     * Edita los datos. No se puede una vez que se está publicando; si está programada, respeta el margen.
     *
     * @return la corrección, si Raúl ha cambiado el texto o los hashtags que propuso Claude
     */
    public @Nullable TextCorrection edit(Details details, Instant now) {
        requireEditable();
        this.platform = details.platform();
        this.type = details.type().strip();
        this.title = details.title().strip();
        this.scheduledOn = details.scheduledOn();
        this.scheduledTime = details.scheduledTime();
        this.timezone = details.timezone();
        this.route = details.route().strip();
        this.note = blankToNull(details.note());
        String newCaption = blankToNull(details.caption());
        String newHashtags = blankToNull(details.hashtags());
        TextCorrection correction = null;
        boolean changed = !Objects.equals(newCaption, caption) || !Objects.equals(newHashtags, hashtags);
        if ((aiCaption != null || aiHashtags != null) && changed) {
            correction = new TextCorrection(aiCaption, newCaption, aiHashtags, newHashtags);
            aiCaption = null;
            aiHashtags = null;
        }
        this.caption = newCaption;
        this.hashtags = newHashtags;
        return correction;
    }

    /** Claude propone el texto y los hashtags: se guardan como propuesta para detectar las correcciones de Raúl. */
    public void proposeTexts(@Nullable String caption, @Nullable String hashtags) {
        setTexts(caption, hashtags);
        this.aiCaption = this.caption;
        this.aiHashtags = this.hashtags;
    }

    /**
     * Raúl pidió los textos a mano: el de Claude sustituye al que hubiera, incluso si era de Raúl. Ese texto queda guardado
     * para poder recuperarlo con {@link #restorePreviousText()}.
     */
    public void replaceWithAiTexts(@Nullable String caption, @Nullable String hashtags) {
        requireEditable();
        if (hasOwnText()) {
            previousCaption = this.caption;
            previousHashtags = this.hashtags;
        }
        proposeTexts(caption, hashtags);
    }

    /** Hay un texto de Raúl guardado que Claude sustituyó. */
    public boolean hasPreviousText() { return previousCaption != null || previousHashtags != null; }

    /** Devuelve el texto de Raúl que sustituyó Claude. El de Claude se descarta (el que queda es de Raúl). */
    public void restorePreviousText() {
        if (!hasPreviousText()) throw new DomainException("No hay un texto anterior que recuperar.");
        setTexts(previousCaption, previousHashtags);
        aiCaption = null;
        aiHashtags = null;
        previousCaption = null;
        previousHashtags = null;
    }

    /** Hay un texto o unos hashtags que no son la propuesta de Claude sin tocar: los puso o los corrigió Raúl. */
    public boolean hasOwnText() {
        return (caption != null && !caption.equals(aiCaption)) || (hashtags != null && !hashtags.equals(aiHashtags));
    }

    /** Raúl descarta el texto: se borran el texto, los hashtags y la propuesta de Claude. Devuelve lo descartado. */
    public String discardTexts() {
        if (caption == null && hashtags == null) throw new DomainException("No hay texto que descartar.");
        String discarded = (caption == null ? "" : caption) + (hashtags == null ? "" : "\n" + hashtags);
        setTexts(null, null);
        aiCaption = null;
        aiHashtags = null;
        return discarded.strip();
    }

    /**
     * Mientras está programada (o publicándose, o publicada) no se cambia nada: la vía ya tiene esta versión. Para
     * cambiarla, Raúl la vuelve a «Aprobada».
     */
    public void requireEditable() {
        if (status == PublicationStatus.SCHEDULED) {
            throw new DomainException("Está programada: para cambiarla, vuelve a «Aprobada» y prográmala otra vez.");
        }
        if (status == PublicationStatus.PUBLISHING || status == PublicationStatus.PUBLISHED) {
            throw new DomainException("No se cambia una publicación que se está publicando o ya está publicada.");
        }
        if (removalPending()) {
            throw new DomainException("Hay un borrado pendiente en Publer de esta publicación: espera a que Claude la borre antes de cambiarla.");
        }
    }

    /** Cambia el sonido pedido. No se cambia mientras está programada, publicándose o publicada. */
    public void setSound(PublicationSound newSound) {
        requireEditable();
        this.sound = java.util.Objects.requireNonNull(newSound);
    }

    /** Texto y hashtags propuestos (por Claude o por Raúl). No se cambian mientras está programada o publicándose. */
    public void setTexts(@Nullable String caption, @Nullable String hashtags) {
        requireEditable();
        this.caption = blankToNull(caption);
        this.hashtags = blankToNull(hashtags);
    }

    /**
     * Marca de una publicación cancelada cuyo borrado en Publer está pedido y aún no ha vuelto (decisión 66). Mientras dura,
     * no se cambia el texto ni se vuelve a Idea: el borrado busca la entrada de Publer por su texto (decisión 79).
     */
    public static final String PENDING_REMOVAL_FLAG = "Pendiente de borrar en Publer";

    /** Hay un borrado pendiente en Publer para esta publicación. */
    public boolean removalPending() { return flag != null && flag.startsWith(PENDING_REMOVAL_FLAG); }

    /** Cambio de estado pedido por Raúl. Los estados de publicación los pone solo SocialHub. */
    public void changeStatus(PublicationStatus next, Instant now, Duration minMargin) {
        if (removalPending() && next == PublicationStatus.IDEA) {
            throw new DomainException("Hay un borrado pendiente en Publer de esta publicación: espera a que Claude la borre antes de devolverla a Idea.");
        }
        if (AUTOMATIC.contains(next)) {
            throw new DomainException("«" + next.label() + "» solo lo pone SocialHub al publicar, con confirmación.");
        }
        if (next == PublicationStatus.SCHEDULED) requireMargin(scheduledAt(), now, minMargin);
        moveTo(next, ACTOR_RAUL);
    }

    /** Nunca al instante: la hora tiene que quedar a {@code minMargin} o más de ahora (el «Margen mínimo de publicación»). */
    private static void requireMargin(Instant when, Instant now, Duration minMargin) {
        if (when.isBefore(now.plus(minMargin))) {
            throw new DomainException("Para programarla, la hora de publicación debe quedar al menos a "
                    + com.socialhub.platform.SpanText.of(minMargin) + " de ahora.");
        }
    }

    private static @Nullable String blankToNull(@Nullable String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    public void moveTo(PublicationStatus next) {
        moveTo(next, ACTOR_SOCIALHUB);
    }

    /** Pasa a otro estado, quedando anotado en el historial con quién lo ha cambiado. */
    public void moveTo(PublicationStatus next, String actor) {
        if (next == PublicationStatus.PUBLISHED) {
            throw new DomainException("Una publicación solo pasa a «Publicada» con confirmación de la plataforma.");
        }
        if (!status.canMoveTo(next)) {
            throw new DomainException("No se puede pasar de «" + status.label() + "» a «" + next.label() + "».");
        }
        record(status, next, actor, null);
        status = next;
    }

    /**
     * Comprueba que se puede cambiar la fecha sin cambiar nada: solo si está aprobada o programada y, si está
     * programada, con el margen mínimo de publicación desde ahora.
     *
     * Con un borrado pendiente en Publer no se cambia la fecha: el borrado busca la entrada por su fecha (decisión 79).
     *
     * @return el instante de la nueva fecha
     */
    public Instant checkReschedule(LocalDate on, LocalTime time, Instant now, Duration minMargin) {
        if (removalPending()) {
            throw new DomainException("Hay un borrado pendiente en Publer de esta publicación: espera a que Claude la borre antes de cambiar la fecha.");
        }
        if (status != PublicationStatus.SCHEDULED && status != PublicationStatus.APPROVED) {
            throw new DomainException("Solo se cambia la fecha de una publicación aprobada o programada.");
        }
        Instant when = on.atTime(time).atZone(ZoneId.of(timezone)).toInstant();
        if (status == PublicationStatus.SCHEDULED) requireMargin(when, now, minMargin);
        return when;
    }

    /**
     * Cambia la fecha y la hora en un solo paso, anotado en el historial. Una programada sigue programada: quien
     * llama retira antes el encargo anterior y la vuelve a programar.
     */
    public void reschedule(LocalDate on, LocalTime time, Instant now, Duration minMargin) {
        checkReschedule(on, time, now, minMargin);
        String before = scheduledOn + " " + scheduledTime;
        this.scheduledOn = on;
        this.scheduledTime = time;
        record(status, status, ACTOR_RAUL, "Fecha: " + before + " → " + on + " " + time);
    }

    /** Hay margen mínimo de publicación entre ahora y la hora de publicación. */
    public boolean hasMargin(Instant now, Duration minMargin) {
        return !scheduledAt().isBefore(now.plus(minMargin));
    }

    private void record(@Nullable PublicationStatus from, PublicationStatus to, String actor, @Nullable String reason) {
        pendingChanges.add(new StatusChange(null, from, to, actor, reason));
    }

    /** Cambios que faltan por guardar en el historial. Quien guarda la publicación los escribe y los vacía. */
    public List<StatusChange> drainPendingChanges() {
        List<StatusChange> drained = List.copyOf(pendingChanges);
        pendingChanges.clear();
        return drained;
    }

    /**
     * Confirma la publicación. Exige que se esté publicando y una prueba externa: el identificador de la
     * plataforma o la comprobación en la vista de Publer.
     */
    public void confirmPublished(@Nullable String externalId, @Nullable String confirmation, Instant at) {
        if (status != PublicationStatus.PUBLISHING) {
            throw new DomainException("Solo se confirma una publicación que se está publicando.");
        }
        if ((externalId == null || externalId.isBlank()) && (confirmation == null || confirmation.isBlank())) {
            throw new DomainException("Falta la confirmación de la plataforma.");
        }
        this.externalId = externalId;
        this.confirmation = confirmation == null || confirmation.isBlank() ? "ID externo " + externalId : confirmation;
        this.publishedAt = at;
        record(this.status, PublicationStatus.PUBLISHED, ACTOR_SOCIALHUB, null);
        this.status = PublicationStatus.PUBLISHED;
    }

    /**
     * La red ya la tiene publicada aunque se cancelara antes (decisión 73): pasa de Cancelada a Publicada con lo que
     * se ha leído en la red. Lo anota Claude en la lectura del calendario, no Raúl.
     */
    public void publishedDespiteCancel(@Nullable String externalId, @Nullable String url, Instant at) {
        if (status != PublicationStatus.CANCELLED) {
            throw new DomainException("Solo una cancelada pasa a publicada por lo que lee la red.");
        }
        if ((externalId == null || externalId.isBlank()) && (url == null || url.isBlank())) {
            throw new DomainException("Falta el identificador o el enlace que da la red.");
        }
        this.externalId = externalId;
        this.confirmation = url == null || url.isBlank() ? "ID externo " + externalId : url;
        this.publishedAt = at;
        record(PublicationStatus.CANCELLED, PublicationStatus.PUBLISHED, ACTOR_CLAUDE,
                "Publicada en la red; estaba cancelada en SocialHub");
        this.status = PublicationStatus.PUBLISHED;
    }

    public void flag(@Nullable String text) { this.flag = text; }
}
