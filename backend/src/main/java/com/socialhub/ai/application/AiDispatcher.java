package com.socialhub.ai.application;

import com.socialhub.ai.AiContextProvider;
import com.socialhub.ai.AiHeldOrders;
import com.socialhub.ai.AiSettings;
import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequest;
import com.socialhub.ai.domain.AiRequestId;
import com.socialhub.ai.domain.AiRequestRepository;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.ai.domain.ClaudeModel;
import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.production.AiTask;
import com.socialhub.production.ProductionAiTasks;
import com.socialhub.promotion.PromotionQueries;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * Cada 30 s, en modo real: los encargos a Claude en cola salen hacia {@code <Encargos de la marca>/para-claude},
 * por orden de llegada y sin pasar del límite diario. Los dos primeros intentos usan el modelo de la tarea; el tercero,
 * un nivel más arriba.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class AiDispatcher {

    /** Objetivo del encargo a Publer: sin el título de trabajo de la publicación. */
    static final String PUBLER_GOAL = "Programa en Publer la publicación de «inputs.publication» con su texto, hashtags y archivos, "
            + "a la hora indicada. No la publiques al momento.";

    private final ProductionAiTasks production;
    private final PromotionQueries promotions;
    private final AiSettings settings;
    private final AiRequestRepository requests;
    private final ObjectMapper json;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final AiHandlers handlers;
    private final java.util.List<AiContextProvider> contexts;
    private final HeldOrders held;
    private final AiUrgentRule urgency;
    private final ApplicationEventPublisher events;
    /** Encargos de esta ronda que esperan a Raúl. */
    private java.util.Map<String, AiHeldOrders.Held> holding = HeldOrders.collector();
    /** Propuestas de esta ronda paradas por Drive o por el límite diario. */
    private java.util.Map<String, AiHeldOrders.Stalled> stalling = HeldOrders.stalledCollector();

    /** @return cuántos encargos han salido */
    int dispatchQueued() {
        int sent = 0;
        holding = HeldOrders.collector();
        stalling = HeldOrders.stalledCollector();
        for (AiTask task : production.queuedAiTasks()) {
            try {
                if (dispatch(task)) sent++;
            } catch (RuntimeException e) {
                log.warn("El encargo {} no ha podido salir: {}", task.id(), e.toString());
                hold(task, "No se ha podido dejar en Drive: " + e.getMessage()
                        + ". Se vuelve a intentar en el siguiente envío.");
            }
        }
        stallBlockedProposals();
        // Solo si cambia lo retenido, para no despertar a la pantalla cada 30 s sin motivo
        if (held.replace(holding, stalling)) events.publishEvent(new FactoryChanged("ai", null));
        return sent;
    }

    /**
     * Las propuestas bloqueadas por la carpeta de «Encargos» (ya no están en cola, pero siguen paradas por Drive) también
     * cuentan: si no, el motivo desaparecería en la ronda siguiente, a los 30 s.
     */
    private void stallBlockedProposals() {
        for (ProductionAiTasks.BlockedAi blocked : production.blockedAiTasks()) {
            AiTask task = blocked.task();
            if (task.promotionId() == null
                    || AiRequestType.ofTaskType(task.type()).filter(t -> t == AiRequestType.WEEKLY_PROPOSALS).isEmpty()) continue;
            try {
                Optional<String> orders = promotions.brandOrdersFolder(promotions.brandOf(task.promotionId()));
                if (orders.isPresent() && orders.get().equals(blocked.waitingFor()) && !AiFolders.available(orders.get())) {
                    stall(task, AiRequestType.WEEKLY_PROPOSALS, AiHeldOrders.Cause.DRIVE_UNAVAILABLE, 0);
                }
            } catch (RuntimeException e) {
                log.debug("No se ha podido comprobar la carpeta del encargo {}: {}", task.id(), e.toString());
            }
        }
    }

    private boolean dispatch(AiTask task) {
        Optional<AiRequestType> type = AiRequestType.ofTaskType(task.type());
        if (type.isEmpty()) {
            hold(task, "Tipo de encargo desconocido: " + task.type());
            return false;
        }
        if (task.promotionId() == null) {
            hold(task, "El encargo no tiene promoción: no se sabe a qué marca enviarlo.");
            return false;
        }
        String brandId = promotions.brandOf(task.promotionId());
        AiJob job = jobOf(task, type.get(), brandId);
        if (handlers.of(type.get()).map(h -> h.obsolete(job)).orElse(false)) {
            String why = "Retirada: ya no hacía falta enviarla";
            production.withdrawAi(task.id(), why);
            handlers.of(type.get()).ifPresent(h -> h.onCancelled(job, why));
            log.info("Encargo {} ({}) cancelado: ya no tiene nada que preparar", task.id(), type.get());
            return false;
        }
        Optional<String> orders = promotions.brandOrdersFolder(brandId);
        if (orders.isEmpty()) {
            hold(task, "La marca no tiene carpeta de «Encargos». Indícala o créala en Marcas → Carpetas de Drive.");
            return false;
        }
        if (!AiFolders.available(orders.get())) {
            production.blockQueued(task.id(), "La carpeta de «Encargos» (" + orders.get() + ") no está disponible en este "
                    + "ordenador. ¿Está abierto Google Drive para ordenador? Saldrá sola cuando aparezca.", orders.get());
            stall(task, type.get(), AiHeldOrders.Cause.DRIVE_UNAVAILABLE, 0);
            return false;
        }
        int limit = settings.dailyLimit();
        if (type.get().countsInDailyLimit() && settings.usedToday() >= limit) {
            production.keepQueued(task.id(), "Límite diario de encargos a Claude alcanzado (" + limit
                    + "). Sale mañana, o sube el límite en «Claude».");
            stall(task, type.get(), AiHeldOrders.Cause.DAILY_LIMIT, limit);
            return false;
        }

        ClaudeModel current = ClaudeModel.valueOf(task.model());
        ClaudeModel model = task.attempt() >= 3 ? ClaudeModel.max(current, settings.model(type.get()).up()) : current;
        AiRequestId requestId = AiRequestId.random();
        Written written = write(orders.get(), task, type.get(), brandId, model, requestId);
        Path file = written.file();
        Instant now = clock.instant();
        try {
            transactions.executeWithoutResult(status -> {
                requests.save(AiRequest.sent(requestId, task.id(), brandId, task.promotionId(), type.get(), model,
                        task.attempt(), file.toString(), now, written.urgent()));
                production.delegateToAi(task.id(), model.name(), "Encargada a Claude " + model.label()
                        + " (intento " + task.attempt() + "): espera su resultado en «" + AiFolders.FROM_CLAUDE + "».");
            });
        } catch (RuntimeException e) {
            // Por ejemplo, otro encargo la sustituyó mientras se escribía: el archivo ya está en Drive y nadie lo espera
            try {
                Files.deleteIfExists(file);
            } catch (IOException | RuntimeException ignored) {
                log.warn("No se ha podido borrar el archivo del encargo {} tras fallar: {}", file, ignored.toString());
            }
            throw e;
        }
        log.info("Encargo {} ({}) enviado a Claude {}{}: {}", task.id(), type.get(), model.label(),
                written.urgent() ? " (urgente)" : "", file);
        return true;
    }

    /** Las propuestas de una promoción no salen por Drive o por el límite diario: lo recoge «Qué hacer ahora». */
    private void stall(AiTask task, AiRequestType type, AiHeldOrders.Cause cause, int limit) {
        if (type == AiRequestType.WEEKLY_PROPOSALS && task.promotionId() != null) {
            stalling.put(task.id(), new AiHeldOrders.Stalled(task.promotionId(), cause, limit));
        }
    }

    /** Sigue en cola por algo que tiene que arreglar Raúl: queda anotado en la tarea y sale en «Necesita atención». */
    private void hold(AiTask task, String reason) {
        production.keepQueued(task.id(), reason);
        Optional<AiRequestType> type = AiRequestType.ofTaskType(task.type());
        String station = type.map(AiRequestType::stationId).orElse("gen");
        holding.put(task.id(), new AiHeldOrders.Held(task.id(), station, task.title(), reason, task.promotionId(),
                type.orElse(null)));
    }

    /** Escribe el encargo con otro nombre y lo renombra al final, para que nadie lea un archivo a medias. */
    /** El archivo del encargo y si salió marcado como urgente. */
    private record Written(Path file, boolean urgent) {}

    private Written write(String ordersFolder, AiTask task, AiRequestType type, String brandId, ClaudeModel model,
                       AiRequestId requestId) {
        try {
            Path dir = Files.createDirectories(Path.of(ordersFolder).resolve(type.onPc() ? AiFolders.TO_CLAUDE_PC : AiFolders.TO_CLAUDE));
            Files.createDirectories(Path.of(ordersFolder).resolve(AiFolders.FROM_CLAUDE));
            Map<String, Object> request = new LinkedHashMap<>();
            request.put("contract", "socialhub.task-request");
            request.put("version", 1);
            request.put("taskId", task.id());
            request.put("brand", brandId);
            request.put("promotion", task.promotionId());
            request.put("type", type.contractType());
            // «Programar en Publer» no lleva el título de trabajo: lo que Claude escribe en la red sale solo del texto de la publicación
            boolean workTitleHidden = type.hidesWorkTitle();
            request.put("goal", workTitleHidden ? PUBLER_GOAL : task.goal());
            Map<String, Object> inputs = new LinkedHashMap<>();
            inputs.put("title", workTitleHidden ? type.label() : task.title());
            inputs.put("items", task.inputs());
            AiJob job = jobOf(task, type, brandId);
            Map<String, Object> identity = promotions.identityForAi(task.promotionId());
            if (!identity.isEmpty()) inputs.put("brand_identity", identity);
            contexts.forEach(c -> inputs.putAll(c.context(task.promotionId(), brandId)));
            handlers.of(type).ifPresent(h -> inputs.putAll(h.inputs(job)));
            inputs.putAll(AiWritingRules.forOrder(type, identity, inputs));
            List<String> skills = AiSkills.forOrder(type, inputs);
            if (!skills.isEmpty()) {
                inputs.put("skills", skills);
                inputs.put("skills_note", AiSkills.NOTE);
            }
            if (!task.humanAnswers().isEmpty()) inputs.put("human_answers", humanAnswers(task));
            request.put("inputs", inputs);
            List<String> rules = new ArrayList<>(promotions.rulesFor(task.promotionId()));
            rules.addAll(AiStandingRules.forType(type));
            request.put("rules", rules);
            request.put("model", model.name().toLowerCase(java.util.Locale.ROOT));
            @org.jspecify.annotations.Nullable Instant deadline = handlers.of(type).map(h -> h.deadline(job)).orElse(null);
            if (deadline != null) request.put("deadline", deadline.toString());
            // Las pasadas de las 8:00 a las 18:00 solo hacen los urgentes: lo pedido a mano, lo que vence antes de la pasada de la noche y el contenido de publicaciones cercanas
            @org.jspecify.annotations.Nullable Instant contentDue = handlers.of(type).map(h -> h.contentDueAt(job)).orElse(null);
            boolean urgent = urgency.urgent(type.onPc(), task.manual(), deadline, contentDue, clock.instant());
            request.put("urgent", urgent);
            request.put("origin", task.manual() ? "manual" : "auto");
            request.put("idempotencyKey", requestId.value());
            Path target = fresh(dir, task.id() + "-" + task.attempt());
            Path partial = dir.resolve("." + target.getFileName() + ".part");
            Files.writeString(partial, json.writerWithDefaultPrettyPrinter().writeValueAsString(request));
            return new Written(Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE), urgent);
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    /** Lo que Claude preguntó en intentos anteriores y lo que Raúl contestó, de más antigua a más reciente. */
    private static List<Map<String, Object>> humanAnswers(AiTask task) {
        return task.humanAnswers().stream().map(a -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("question", a.question());
            item.put("answer", a.answer());
            item.put("answered_at", a.answeredAt().toString());
            return item;
        }).toList();
    }

    private AiJob jobOf(AiTask task, AiRequestType type, String brandId) {
        return new AiJob(task.id(), type, java.util.Objects.requireNonNull(task.promotionId()), brandId,
                task.title(), task.goal(), task.inputs(), task.createdAt(), lastRequestPath(task.id()), task.manual());
    }

    /** El archivo del último envío de ese encargo (si es un reintento), para los manejadores que lo necesitan. */
    private @org.jspecify.annotations.Nullable String lastRequestPath(String taskId) {
        var sentBefore = requests.ofTask(taskId);
        return sentBefore.isEmpty() ? null : sentBefore.getLast().requestPath();
    }

    private static Path fresh(Path dir, String name) {
        Path candidate = dir.resolve(name + ".json");
        for (int n = 2; Files.exists(candidate, LinkOption.NOFOLLOW_LINKS); n++) {
            candidate = dir.resolve(name + "_" + n + ".json");
        }
        return candidate;
    }
}
