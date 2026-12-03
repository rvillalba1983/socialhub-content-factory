package com.socialhub.pieces.application;

import com.socialhub.pieces.domain.LoadedSpec;
import com.socialhub.pieces.domain.PieceBatch;
import com.socialhub.pieces.domain.PieceResult;
import com.socialhub.production.ResourceUnavailableException;
import com.socialhub.production.TaskExecutor;
import com.socialhub.production.TaskRun;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.PublishingCommands;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Tarea {@code GENERATE_PIECES}: genera las piezas de un spec.json (lo que hacía promo.py). */
@Component
@RequiredArgsConstructor
class GeneratePiecesExecutor implements TaskExecutor {

    static final String TYPE = "GENERATE_PIECES";
    static final String AGENT = "Piezas · Java 2D y FFmpeg";

    private final SpecReader reader;
    private final PieceGenerator generator;
    private final PromotionQueries promotions;
    private final PiecePublications publications;
    private final PublishingCommands publishing;
    private final BrandLooks looks;
    private final GenerationSetups setups;

    @Override public String type() { return TYPE; }
    @Override public String agentName() { return AGENT; }
    @Override public Duration timeout() { return Duration.ofMinutes(45); }

    @Override
    public String run(TaskRun run) throws Exception {
        if (run.promotionId() == null) throw new IllegalStateException("La tarea no tiene promoción");
        if (run.inputs().isEmpty()) throw new IllegalStateException("La tarea no indica el spec.json");
        List<String> folders = promotions.driveFolders(run.promotionId());
        requireFolderOf(run.inputs().getFirst(), folders);
        LoadedSpec loaded = reader.load(run.inputs().getFirst(), folders);
        publications.check(run.promotionId(), loaded.spec());
        run.log("Spec leído: " + loaded.spec().piezas().size() + " piezas");
        PieceBatch batch = generator.generate(loaded.spec(), loaded.files(), looks.of(run.promotionId()), run::log, run::progress,
                setups.of(run.promotionId(), loaded.spec()));
        int files = batch.pieces().stream().mapToInt(p -> p.files().size()).sum();
        for (PieceResult piece : batch.pieces()) {
            if (piece.publication() == null || piece.files().isEmpty()) continue;
            List<PublishingCommands.GeneratedFile> generated = piece.files().stream().map(file -> {
                var source = piece.sourceOf(file);
                return new PublishingCommands.GeneratedFile(file, source == null ? null : source.page(),
                        source == null ? null : source.imageName());
            }).toList();
            var sound = piece.sound() == null ? null
                    : new PublishingCommands.SoundChoice(piece.sound().mode(), piece.sound().track());
            int added = publishing.attachGeneratedPieces(run.promotionId(), piece.publication(), generated, sound);
            run.log(piece.name() + ": " + added + " archivos asociados a la publicación " + piece.publication());
        }
        return batch.pieces().size() + " piezas (" + files + " archivos) en " + batch.outputDir()
                + (batch.readme() == null ? "" : " · LEEME: " + batch.readme().getFileName());
    }

    /**
     * Si la carpeta de la promoción que contiene el spec no está (G: sin montar), la tarea se bloquea y espera
     * en lugar de fallar.
     */
    static void requireFolderOf(String specPath, List<String> folders) {
        Path spec;
        try {
            spec = canonical(Path.of(specPath));
        } catch (InvalidPathException e) {
            return;
        }
        for (String folder : folders) {
            Path root;
            try {
                root = canonical(Path.of(folder));
            } catch (InvalidPathException e) {
                continue;
            }
            if (spec.startsWith(root) && !Files.isDirectory(root)) {
                throw new ResourceUnavailableException(folder, "La carpeta «" + folder + "» no está disponible en este "
                        + "ordenador. ¿Está abierto Google Drive para ordenador? La tarea seguirá sola cuando aparezca.");
            }
        }
    }

    /**
     * Ruta comparable aunque no exista: la parte que existe se pasa a su ruta real y se le añade el resto. Así,
     * en Windows, «RUNNER~1» y «runneradmin» (nombres cortos y largos) acaban igual.
     */
    static Path canonical(Path path) {
        Path absolute = path.toAbsolutePath().normalize();
        Path existing = absolute;
        while (existing != null && !Files.exists(existing)) existing = existing.getParent();
        if (existing == null) return absolute;
        try {
            return existing.toRealPath().resolve(existing.relativize(absolute)).normalize();
        } catch (java.io.IOException e) {
            return absolute;
        }
    }
}
