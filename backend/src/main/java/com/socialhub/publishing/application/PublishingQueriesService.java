package com.socialhub.publishing.application;

import com.socialhub.platform.NotFoundException;
import com.socialhub.publishing.PublishingQueries;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationFile;
import com.socialhub.publishing.domain.PublicationFileRepository;
import com.socialhub.publishing.domain.PublicationFilter;
import com.socialhub.publishing.domain.PublicationPage;
import com.socialhub.publishing.domain.PublicationRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class PublishingQueriesService implements PublishingQueries {

    private final PublicationRepository publications;
    private final PublicationFileRepository files;
    private final com.socialhub.publishing.domain.PublishJobRepository jobs;
    private final List<PublishRoute> routes;
    private final com.socialhub.publishing.domain.MetricsRepository metricsRepository;
    private final PubloraService publora;
    private final com.socialhub.promotion.PromotionQueries promotionQueries;
    private final PublicationInsights insights;
    private final com.socialhub.settings.PublishSettings settings;

    

    

    

    /** Estados de «camino a publicar»: aún no programadas en una vía. */
    private static final java.util.Set<com.socialhub.publishing.domain.PublicationStatus> ON_THE_WAY = java.util.EnumSet.of(
            com.socialhub.publishing.domain.PublicationStatus.IN_PRODUCTION, com.socialhub.publishing.domain.PublicationStatus.DRAFT,
            com.socialhub.publishing.domain.PublicationStatus.IN_REVIEW, com.socialhub.publishing.domain.PublicationStatus.APPROVED);

    /**
     * Publicaciones de camino a publicar (en producción, borrador, en revisión o aprobadas) con fecha entre esos días (ambos
     * incluidos) que Publora no puede publicar: sin clave, sin cuenta de su red para su marca o con «No uso Publora».
     */
    @Override
    public List<Unroutable> withoutPubloraRoute(java.time.LocalDate from, java.time.LocalDate to,
                                                java.util.function.Function<String, String> brandOfPromotion) {
        List<Unroutable> result = new java.util.ArrayList<>();
        java.util.Map<String, PubloraService.Gap> cache = new java.util.HashMap<>();
        for (Publication p : publications.findAll()) {
            if (!ON_THE_WAY.contains(p.getStatus()) || p.getScheduledOn().isBefore(from) || p.getScheduledOn().isAfter(to)) continue;
            String brand = brandOfPromotion.apply(p.getPromotionId());
            if (brand == null) continue;
            var gap = cache.computeIfAbsent(brand + "|" + p.getPlatform(), k -> publora.gap(brand, p.getPlatform()));
            if (gap != PubloraService.Gap.NONE) {
                result.add(new Unroutable(p.getPromotionId(), p.getScheduledOn(),
                        p.getPlatform() == com.socialhub.publishing.domain.Platform.INSTAGRAM ? "Instagram" : "TikTok", gap));
            }
        }
        return result;
    }

    

    /**
     * Publicaciones de camino a publicar (en producción, borrador, en revisión o aprobadas) a las que ya no les quedan
     * el margen mínimo de publicación hasta su hora (o cuya hora ya pasó), por hora de publicación.
     */
    @Override
    public List<WithoutMargin> withoutMargin(java.time.Instant now) {
        return publications.findAll().stream()
                .filter(p -> ON_THE_WAY.contains(p.getStatus()) && p.scheduledAt().isBefore(now.plus(settings.minMarginFor(p.getPlatform().name()))))
                .sorted(java.util.Comparator.comparing(Publication::scheduledAt))
                .map(p -> new WithoutMargin(p.getPromotionId(), p.getId(), p.getTitle(), p.scheduledAt(), p.getPlatform().name()))
                .toList();
    }

    @Override
    public List<NotScheduled> approvedNotScheduled(java.time.Instant now, java.time.Duration ahead) {
        return publications.findAll().stream()
                .filter(p -> p.getStatus() == com.socialhub.publishing.domain.PublicationStatus.APPROVED)
                .map(p -> new NotScheduled(p.getPromotionId(), p.getId(), p.getTitle(), p.scheduledAt(),
                        p.scheduledAt().minus(settings.minMarginFor(p.getPlatform().name()))))
                .filter(n -> !n.deadline().isBefore(now) && n.deadline().isBefore(now.plus(ahead)))
                .sorted(java.util.Comparator.comparing(NotScheduled::deadline))
                .toList();
    }

    @Override
    public java.util.Map<String, Insight> insights() { return insights.all(); }

    @Override
    public List<DuplicateGroup> duplicateGroups() {
        var all = insights.publicationsRead();
        var byId = new java.util.HashMap<String, Publication>();
        all.forEach(p -> byId.put(p.getId(), p));
        // Solo los grupos en los que aún se puede descartar alguna (si todas están publicadas, ya no hay nada que hacer)
        return com.socialhub.publishing.domain.DuplicateDetector.find(all, insights.brandsRead()::get).stream()
                .filter(g -> g.publicationIds().stream().anyMatch(id -> byId.get(id).getStatus()
                        .canMoveTo(com.socialhub.publishing.domain.PublicationStatus.CANCELLED)))
                .map(g -> new DuplicateGroup(g.promotionId(), g.title(), g.day(),
                        g.platform() == com.socialhub.publishing.domain.Platform.INSTAGRAM ? "Instagram" : "TikTok",
                        g.reason() == com.socialhub.publishing.domain.DuplicateDetector.Reason.SAME_TITLE, g.publicationIds()))
                .toList();
    }

    @Override
    public SlotProposal nextFreeSlot(String publicationId) {
        return insights.proposal(publications.findById(publicationId)
                .orElseThrow(() -> new NotFoundException("No existe la publicación " + publicationId)));
    }

    /** Métricas de la publicación, si ya se pidieron. */
    @Override
    public java.util.Optional<com.socialhub.publishing.domain.MetricsEntry> metrics(String publicationId) {
        if (!publications.exists(publicationId)) throw new NotFoundException("No existe la publicación " + publicationId);
        return metricsRepository.find(publicationId);
    }

    /** Métricas agregadas de la promoción (solo con las publicaciones medidas). */
    @Override
    public com.socialhub.publishing.domain.PromotionMetricsReport promotionMetrics(String promotionId) {
        promotionQueries.brandOf(promotionId); // 404 si la promoción no existe
        var metrics = new java.util.HashMap<String, com.socialhub.publishing.domain.MetricsEntry>();
        metricsRepository.all().forEach(m -> metrics.put(m.publicationId(), m));
        var mine = publications.findAll().stream().filter(p -> p.getPromotionId().equals(promotionId)).toList();
        return com.socialhub.publishing.domain.PromotionMetricsReport.of(mine, metrics);
    }

    /** Cómo va la publicación (solo si alguna vez se programó). */
    @Override
    public java.util.Optional<com.socialhub.publishing.domain.PublishJob> publishJob(String publicationId) {
        if (!publications.exists(publicationId)) throw new NotFoundException("No existe la publicación " + publicationId);
        return jobs.find(publicationId);
    }

    @Override
    public List<RouteState> routes() {
        return routes.stream().sorted(java.util.Comparator.comparing(PublishRoute::id))
                .map(r -> new RouteState(r.id(), r.id().label(), r.configured())).toList();
    }

    /**
     * Lo que Raúl tiene que mirar: publicaciones para hacer a mano, con error de publicación o con un posible
     * duplicado en otra vía.
     */
    @Override
    public List<PublishAlert> publishAlerts() {
        List<PublishAlert> alerts = new java.util.ArrayList<>();
        java.util.Set<String> listed = new java.util.HashSet<>();
        var statuses = java.util.EnumSet.of(com.socialhub.publishing.domain.PublishJob.Status.MANUAL,
                com.socialhub.publishing.domain.PublishJob.Status.FAILED);
        for (var job : jobs.withStatus(statuses)) {
            publications.findById(job.getPublicationId()).ifPresent(p -> {
                String flag = p.getFlag();
                if (job.getStatus() == com.socialhub.publishing.domain.PublishJob.Status.MANUAL) {
                    String official = flag != null && flag.startsWith(PublishingEngine.OFFICIAL_FLAG) ? " · " + flag : "";
                    alerts.add(new PublishAlert(p.getId(), false, "Publicar a mano: " + p.getTitle(),
                            "Ninguna vía pudo programarla a tiempo. LEEME: " + job.getManualFile() + official));
                    listed.add(p.getId());
                } else if (p.getStatus() == com.socialhub.publishing.domain.PublicationStatus.PUBLISH_ERROR) {
                    // Con duda o con motivo de la API oficial, se enseña el aviso entero («mira en Instagram…»)
                    boolean doubt = flag != null && flag.startsWith(PublishingEngine.DOUBT_FLAG);
                    boolean official = flag != null && flag.startsWith(PublishingEngine.OFFICIAL_FLAG);
                    alerts.add(new PublishAlert(p.getId(), true, (doubt ? "Revisar antes de reintentar: " : "Error de publicación: ")
                            + p.getTitle(), doubt || official ? flag : job.getLastError() == null ? "Revisa la publicación" : job.getLastError()));
                    listed.add(p.getId());
                }
            });
        }
        for (Publication p : publications.findFlagged()) {
            String flag = p.getFlag();
            if (flag == null || listed.contains(p.getId())) continue;
            if (flag.startsWith(PublishingEngine.LATE_FLAG) || flag.startsWith(PublishingEngine.STILL_SCHEDULED)
                    || flag.startsWith(PublishingEngine.NOT_FOUND_FLAG)) {
                alerts.add(new PublishAlert(p.getId(), false, "Revisa la programación: " + p.getTitle(), flag));
            } else if (flag.startsWith(PublishingEngine.PENDING_REMOVAL_FLAG)) {
                alerts.add(new PublishAlert(p.getId(), false, "Pendiente de borrar en Publer: " + p.getTitle(), flag));
            } else if (flag.startsWith(PublishingEngine.DOUBT_FLAG)) {
                alerts.add(new PublishAlert(p.getId(), true, "Revisar antes de reintentar: " + p.getTitle(), flag));
            } else if (flag.startsWith(PublishingEngine.OFFICIAL_FLAG)
                    && p.getStatus() != com.socialhub.publishing.domain.PublicationStatus.CANCELLED) {
                alerts.add(new PublishAlert(p.getId(), false, "La API oficial de Instagram no pudo: " + p.getTitle(), flag));
            } else if (flag.startsWith(PublishingEngine.DELAY_FLAG)) {
                alerts.add(new PublishAlert(p.getId(), false, "Publicada con retraso: " + p.getTitle(), flag));
            } else if (flag.startsWith(PublishingEngine.SOUND_ATTACHED_FLAG)) {
                alerts.add(new PublishAlert(p.getId(), false, "Comprueba el sonido: " + p.getTitle(), flag));
            } else if (flag.contains(PublishingEngine.SOUND_FLAG)) {
                alerts.add(new PublishAlert(p.getId(), false, "Falta elegir el sonido: " + p.getTitle(), flag));
            }
        }
        var read = insights.publicationsRead();
        scheduledClashes(alerts, read, insights.brandsRead());
        // Resultado de cada publicación con datos reales: falló o se retrasó y aún no tiene aviso
        java.util.Set<String> alerted = new java.util.HashSet<>();
        alerts.forEach(a -> alerted.add(a.publicationId()));
        var byId = new java.util.HashMap<String, Publication>();
        read.forEach(p -> byId.put(p.getId(), p));
        insights.all().forEach((id, insight) -> insight.outcome().filter(com.socialhub.publishing.domain.PublicationOutcome::needsAttention)
                .filter(o -> o.result() == com.socialhub.publishing.domain.PublicationOutcome.Result.FAILED
                        || o.at() == null) // las ya publicadas con retraso tienen su propio aviso
                .ifPresent(o -> {
                    if (!alerted.add(id)) return;
                    var p = byId.get(id);
                    boolean failed = o.result() == com.socialhub.publishing.domain.PublicationOutcome.Result.FAILED;
                    alerts.add(new PublishAlert(id, failed, (failed ? "Falló: " : "Retrasada: ") + p.getTitle(),
                            o.reason() + ". " + o.advice()));
                }));
        return alerts;
    }

    /**
     * Dos publicaciones ya programadas de la misma marca y red que chocan (a menos de la separación de
     * {@link com.socialhub.publishing.domain.FreeSlot#SPACING}): ninguna se puede mover sola, así que se avisa a la
     * más tardía (decisión 83). Solo avisa: no cambia nada.
     */
    private void scheduledClashes(List<PublishAlert> alerts, List<Publication> read, java.util.Map<String, String> brandOf) {
        java.util.Set<String> alerted = new java.util.HashSet<>();
        alerts.forEach(a -> alerted.add(a.publicationId()));
        // Las publicaciones y las marcas ya están leídas en la vista de la fábrica: no hace falta consultar nada más
        var lanes = new java.util.LinkedHashMap<String, List<Publication>>();
        read.stream()
                .filter(p -> p.getStatus() == com.socialhub.publishing.domain.PublicationStatus.SCHEDULED)
                .sorted(java.util.Comparator.comparing(Publication::scheduledAt))
                .forEach(p -> lanes.computeIfAbsent(brandOf.get(p.getPromotionId()) + "|" + p.getPlatform(),
                        k -> new java.util.ArrayList<>()).add(p));
        lanes.values().forEach(lane -> {
            for (int i = 1; i < lane.size(); i++) {
                Publication later = lane.get(i);
                var clash = lane.subList(0, i).stream()
                        .filter(e -> com.socialhub.publishing.domain.FreeSlot.clashes(later.scheduledAt(),
                                List.of(e.scheduledAt()), com.socialhub.publishing.domain.FreeSlot.SPACING))
                        .findFirst();
                if (clash.isEmpty() || !alerted.add(later.getId())) continue;
                alerts.add(new PublishAlert(later.getId(), false, "Choque de horario: " + later.getTitle(),
                        "Está a menos de 30 minutos de «" + clash.get().getTitle() + "», ya programada en la misma marca y red. "
                                + "Ninguna se mueve sola: pasa una a «Aprobada» y reprográmala."));
            }
        });
    }

    @Override
    public PublicationPage page(PublicationFilter filter, long offset, int limit) {
        return publications.find(filter, offset, limit);
    }

    @Override
    public List<Publication> all() { return publications.findAll(); }

    /** Cuántas publicaciones en estado «Propuesta» hay por promoción (solo las promociones que tienen alguna). */
    @Override
    public java.util.Map<String, Long> proposalCounts() {
        return publications.countByPromotion(com.socialhub.publishing.domain.PublicationStatus.PROPOSAL);
    }

    @Override
    public java.util.Map<String, Network> networks(java.util.Collection<String> publicationIds) {
        java.util.Map<String, Network> networks = new java.util.LinkedHashMap<>();
        for (String id : publicationIds) {
            publications.findById(id).ifPresent(p -> networks.put(id, Network.valueOf(p.getPlatform().name())));
        }
        return networks;
    }

    /** La publicación existe y es de esa promoción. */
    @Override
    public boolean belongsTo(String promotionId, String publicationId) {
        return publications.findById(publicationId).map(p -> p.getPromotionId().equals(promotionId)).orElse(false);
    }

    @Override
    public List<PublicationFile> files(String publicationId) {
        if (!publications.exists(publicationId)) throw new NotFoundException("No existe la publicación " + publicationId);
        return files.files(publicationId);
    }

    @Override
    public java.util.Optional<Publication> find(String id) { return publications.findById(id); }

    @Override
    public List<Publication.StatusChange> statusHistory(String publicationId) {
        if (publications.findById(publicationId).isEmpty()) {
            throw new com.socialhub.platform.NotFoundException("No existe la publicación " + publicationId);
        }
        return publications.historyOf(publicationId);
    }

    /** Publicaciones de una promoción entre dos fechas (incluidas), por fecha y hora. */
    @Override
    public List<Publication> between(String promotionId, java.time.LocalDate from, java.time.LocalDate to) {
        return publications.find(new com.socialhub.publishing.domain.PublicationFilter(promotionId, java.util.Set.of(), null,
                from, to, null), 0, 500).items();
    }

    /** Publicaciones aprobadas entre dos fechas (sin ideas, propuestas ni canceladas), para el spec semanal. */
    @Override
    public List<java.util.Map<String, Object>> approvedForAi(String promotionId, java.time.LocalDate from, java.time.LocalDate to) {
        var excluded = java.util.EnumSet.of(com.socialhub.publishing.domain.PublicationStatus.IDEA,
                com.socialhub.publishing.domain.PublicationStatus.PROPOSAL, com.socialhub.publishing.domain.PublicationStatus.CANCELLED);
        return between(promotionId, from, to).stream().filter(p -> !excluded.contains(p.getStatus()))
                .map(PublishingQueriesService::forAi).toList();
    }

    

    /** Publicaciones «En producción» de la promoción que aún no tienen ningún archivo (piezas), por fecha y hora. */
    @Override
    public List<AwaitingContent> awaitingContent(String promotionId) {
        var inProduction = publications.findByPromotionAndStatus(promotionId,
                com.socialhub.publishing.domain.PublicationStatus.IN_PRODUCTION);
        var withFiles = files.withFiles(inProduction.stream().map(Publication::getId).toList());
        return inProduction.stream().filter(p -> !withFiles.contains(p.getId()))
                .sorted(java.util.Comparator.comparing(Publication::scheduledAt))
                .map(p -> new AwaitingContent(p.getId(), p.getTitle(), p.scheduledAt()))
                .toList();
    }

    /** La hora de publicación más próxima de esas publicaciones (se omiten las que no existen o están canceladas). */
    @Override
    public java.util.Optional<java.time.Instant> earliestScheduled(java.util.Collection<String> ids) {
        return ids.stream().map(publications::findById).flatMap(java.util.Optional::stream)
                .filter(p -> p.getStatus() != com.socialhub.publishing.domain.PublicationStatus.CANCELLED)
                .map(Publication::scheduledAt).min(java.util.Comparator.naturalOrder());
    }

    /** Publicaciones de esas ids, como datos sencillos para un encargo a Claude (se omiten las que no existen o están canceladas). */
    @Override
    public List<java.util.Map<String, Object>> forAi(java.util.Collection<String> ids) {
        return ids.stream().map(publications::findById).flatMap(java.util.Optional::stream)
                .filter(p -> p.getStatus() != com.socialhub.publishing.domain.PublicationStatus.CANCELLED)
                .map(PublishingQueriesService::forAi).toList();
    }

    /** Publicaciones entre dos fechas, como datos sencillos para un encargo a Claude. */
    @Override
    public List<java.util.Map<String, Object>> forAi(String promotionId, java.time.LocalDate from, java.time.LocalDate to) {
        return between(promotionId, from, to).stream().map(PublishingQueriesService::forAiWithNote).toList();
    }

    /** Aviso que acompaña al sonido: es un dato de producción, no material para escribir. */
    static final String SOUND_NOTE = "Dato interno de producción (cómo suena el vídeo): NO es texto público. No lo escribas en el texto, "
            + "los hashtags ni las piezas («sin música», «sin sonido», el nombre del tema…).";

    /**
     * La publicación como material de un encargo. Sin la nota interna (hallazgo C y 23-16): lo que Raúl apunta para sí mismo no
     * puede colarse en un texto público.
     */
    static java.util.Map<String, Object> forAi(Publication p) {
        var m = forAiWithNote(p);
        m.remove("note");
        return m;
    }

    /** Con la nota interna: solo para encargos que no escriben textos públicos (propuestas y balance). */
    static java.util.Map<String, Object> forAiWithNote(Publication p) {
        var m = new java.util.LinkedHashMap<String, Object>();
        m.put("id", p.getId());
        m.put("platform", p.getPlatform().name());
        m.put("type", p.getType());
        m.put("title", p.getTitle());
        m.put("scheduled_on", p.getScheduledOn().toString());
        m.put("scheduled_time", p.getScheduledTime().toString());
        m.put("status", p.getStatus().name());
        if (p.getNote() != null) m.put("note", p.getNote());
        if (p.getFlag() != null) m.put("flag", p.getFlag());
        if (p.getConfirmation() != null) m.put("confirmation", p.getConfirmation());
        if (p.getCaption() != null) m.put("caption", p.getCaption());
        if (p.getHashtags() != null) m.put("hashtags", p.getHashtags());
        if (p.getSound().mode() != com.socialhub.publishing.domain.PublicationSound.Mode.NONE) {
            m.put("sound", java.util.Map.of("mode", p.getSound().mode().code(), "track", p.getSound().track(),
                    "public_text", false, "note", SOUND_NOTE));
        }
        return m;
    }
}
