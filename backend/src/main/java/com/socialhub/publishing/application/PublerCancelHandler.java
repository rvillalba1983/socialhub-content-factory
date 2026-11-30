package com.socialhub.publishing.application;

import com.socialhub.ai.AiTypeHandler;
import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.publishing.domain.PublerAccountRepository;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationFileRepository;
import com.socialhub.publishing.domain.PublicationStatus;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * «Cancelar en Publer» (decisión 66): Claude, con Chrome en el PC de Raúl, borra del calendario de Publer la entrada de una
 * publicación cancelada en SocialHub. Es lo único que borra y solo esa entrada: la busca por cuenta, hora y texto. Devuelve
 * {@code outputs.deleted}, {@code found}, {@code published} y {@code summary}.
 */
@Component
class PublerCancelHandler implements AiTypeHandler {

    static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
    /** Cuántos caracteres del texto sirven de clave de búsqueda. */
    static final int TEXT_START = 200;

    private final PublishingQueriesService queries;
    private final PublicationFileRepository files;
    private final PublishingEngine engine;
    private final PublerAccountRepository accounts;

    PublerCancelHandler(PublishingQueriesService queries, PublicationFileRepository files, PublishingEngine engine,
                        PublerAccountRepository accounts) {
        this.queries = queries;
        this.files = files;
        this.engine = engine;
        this.accounts = accounts;
    }

    @Override public AiRequestType type() { return AiRequestType.PUBLER_CANCEL; }

    @Override
    public void validateOrder(String promotionId, List<String> inputs) {
        if (inputs.size() != 1 || queries.find(inputs.getFirst()).filter(p -> p.getPromotionId().equals(promotionId)).isEmpty()) {
            throw new IllegalArgumentException("El encargo lleva una publicación de la promoción");
        }
    }

    /** La publicación tal como hay que buscarla en Publer: nada de lo que se escribe, solo lo que la identifica. */
    static Map<String, Object> publication(Publication p, PublicationFileRepository files) {
        Instant at = p.scheduledAt();
        String madrid = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(ZonedDateTime.ofInstant(at, MADRID));
        String utc = at.toString();
        String caption = p.getCaption() == null ? "" : p.getCaption().strip();
        String start = caption.length() > TEXT_START ? caption.substring(0, TEXT_START) : caption;
        var m = new LinkedHashMap<String, Object>();
        m.put("id", p.getId());
        m.put("platform", p.getPlatform().name());
        m.put("scheduled_at", utc);
        m.put("scheduled_at_madrid", madrid);
        m.put("timezone", p.getTimezone());
        m.put("text_start", start);
        m.put("files", files.files(p.getId()).stream().map(f -> fileName(f.path())).toList());
        return m;
    }

    /** Solo el nombre del archivo, sea cual sea el separador de la ruta (Windows o no). */
    static String fileName(String path) {
        return path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
    }

    @Override
    public Map<String, Object> inputs(AiJob job) {
        Publication p = queries.find(job.inputs().getFirst()).orElseThrow();
        String account = accounts.account(job.brandId(), p.getPlatform()).orElse(null);
        Map<String, Object> m = new LinkedHashMap<>();
        Map<String, Object> view = publication(p, files);
        m.put("publication", view);
        m.put("publer_account", account);
        // Las claves de búsqueda: la cuenta, la hora y el comienzo del texto
        Map<String, Object> search = new LinkedHashMap<>();
        search.put("account", account);
        search.put("time_utc", view.get("scheduled_at"));
        search.put("time_madrid", view.get("scheduled_at_madrid"));
        search.put("tolerance_minutes", PublerScheduleHandler.TOLERANCE.toMinutes());
        search.put("text_start", view.get("text_start"));
        m.put("search", search);
        List<String> how = new ArrayList<>();
        if (account == null) {
            how.add("La marca no tiene indicada su cuenta de Publer para " + p.getPlatform() + ": no borres nada y devuelve status failed con ese motivo.");
        } else {
            how.add("Abre Publer (publer.com) en Chrome con la sesión de Raúl; no inicies sesión por él ni crees cuentas.");
            how.add("Busca en el calendario de Publer, " + PublerScheduleHandler.inAccount(account) + ", la entrada de la hora de «search.time_madrid» "
                    + "(±" + PublerScheduleHandler.TOLERANCE.toMinutes() + " min) cuyo texto empiece por «search.text_start».");
            how.add("Si la encuentras y sigue programada: BORRA solo esa entrada y comprueba que ya no aparece. "
                    + "Devuelve status completed con outputs {deleted: true, found: true, published: false, summary}.");
            how.add("Si ya está publicada: NO la borres. Devuelve status needs_human con el motivo en «error» "
                    + "y outputs {deleted: false, found: true, published: true, summary}.");
            how.add("Si no aparece: no borres nada. Devuelve status completed con outputs {deleted: false, found: false, published: false, summary}.");
            how.add("Si encaja más de una entrada, no borres ninguna: devuelve status needs_human explicando cuáles.");
            how.add("No toques ninguna otra entrada ni ninguna red. Nunca programes ni publiques nada.");
            how.add("Si no puedes hacerlo (sin acceso, Publer no responde…), devuelve status failed con el motivo en «error» (y en «warnings» lo que veas).");
        }
        m.put("how", how);
        m.put("expected_outputs", "deleted (true/false), found (true/false), published (true/false), summary; el motivo, en warnings o error si falla");
        return m;
    }

    /** Pasada su hora la entrada ya salió: Claude lo comprueba y avisa (needs_human), por eso el «deadline» solo sirve para la urgencia. */
    @Override
    public @Nullable Instant deadline(AiJob job) {
        return queries.find(job.inputs().getFirst()).map(Publication::scheduledAt).orElse(null);
    }

    /** Ya no hay nada que borrar: la publicación ha desaparecido o ha vuelto a SocialHub (ya no está cancelada). */
    @Override
    public boolean obsolete(AiJob job) {
        return queries.find(job.inputs().getFirst()).map(p -> p.getStatus() != PublicationStatus.CANCELLED).orElse(true);
    }

    /** Retirado antes de enviarse: su entrada sigue en Publer, así que Raúl la borra a mano. */
    @Override
    public void onCancelled(AiJob job, String reason) {
        engine.removalFailed(job.inputs().getFirst(), "la publicación volvió a SocialHub antes de borrarla");
    }

    @Override
    public String apply(AiJob job, JsonNode outputs, JsonNode result) {
        String id = job.inputs().getFirst();
        queries.find(id).orElseThrow(() -> new IllegalArgumentException("Ya no existe la publicación " + id));
        boolean deleted = outputs.path("deleted").asBoolean(false);
        boolean found = outputs.path("found").asBoolean(false);
        boolean published = outputs.path("published").asBoolean(false);
        if (deleted && published) {
            throw new IllegalArgumentException("«deleted» y «published» a la vez: si estaba publicada no se borra");
        }
        if (deleted) return orEmpty(engine.removedInPubler(id), "Borrada en Publer");
        if (published) {
            return orEmpty(engine.removalFailed(id, "ya está publicada en Publer: no se ha borrado"), "Ya está publicada");
        }
        if (!found && outputs.has("found")) return orEmpty(engine.notFoundInPubler(id), "No aparece en Publer");
        throw new IllegalArgumentException("Falta el resultado: «outputs.deleted: true», «outputs.found: false» o «outputs.published: true»");
    }

    /** Llegó (tarde) el borrado de un encargo retirado: si borró, queda anotado; si no, se descarta. */
    @Override
    public @Nullable String late(AiJob job, JsonNode outputs, JsonNode result) {
        if (!outputs.path("deleted").asBoolean(false)) return null;
        return engine.removedInPubler(job.inputs().getFirst());
    }

    @Override
    public void onFailed(AiJob job, String reason) {
        engine.removalFailed(job.inputs().getFirst(), reason);
    }

    private static String orEmpty(@Nullable String text, String fallback) { return text == null ? fallback : text; }
}
