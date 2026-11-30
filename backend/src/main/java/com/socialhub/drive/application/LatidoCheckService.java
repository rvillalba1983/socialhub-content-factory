package com.socialhub.drive.application;

import com.socialhub.armory.ArmoryRegistry;
import com.socialhub.drive.LatidoCheck;
import com.socialhub.platform.AppMode;
import com.socialhub.platform.AppModeHolder;
import com.socialhub.promotion.PromotionQueries;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Cada día, las tareas programadas escriben «latido.txt» en las carpetas de trabajo de cada marca. Si a alguna le
 * falta el de hoy (o no es accesible), SocialHub lo avisa en «Necesita atención» (decisiones 41 y 42).
 */
@Slf4j
@Service
@RequiredArgsConstructor
class LatidoCheckService implements LatidoCheck {

    static final String ID = "latidos";
    static final String NAME = "Latidos de las carpetas";
    static final String DESCRIPTION = "Cada día, las tareas programadas escriben «latido.txt» en las carpetas que usan. "
            + "Si falta o no es de hoy, SocialHub avisa antes de la pasada de las 00:30.";
    static final String FILE = "latido.txt";
    static final String INFO = "info";
    static final List<String> ORDER_SUBFOLDERS = List.of("para-claude", "de-claude", "para-claude-pc");
    static final ZoneId ZONE = ZoneId.of("Europe/Madrid");

    private final PromotionQueries promotions;
    private final ArmoryRegistry armory;
    private final Clock clock;
    private volatile @Nullable String last;

    record Result(String status, String note) {}

    @Override
    public void check() {
        AppModeHolder.runIn(AppMode.REAL, () -> {
            try {
                LocalDate today = LocalDate.now(clock.withZone(ZONE));
                Result result = evaluate(workFolders(), today);
                String key = result.status() + "|" + result.note();
                if (!Objects.equals(key, last)) {
                    armory.registerService(ID, NAME, DESCRIPTION, result.status(), result.note(), List.of());
                    if (last != null || !"OK".equals(result.status())) log.info("Latidos: {} · {}", result.status(), result.note());
                    last = key;
                }
            } catch (RuntimeException e) {
                log.warn("Comprobación de latidos omitida: {}", e.toString());
            }
        });
    }

    /** Las carpetas de trabajo de cada marca: «generados» entera, «info» y las tres subcarpetas de Encargos. */
    List<Path> workFolders() {
        Set<Path> folders = new LinkedHashSet<>();
        for (String brandId : promotions.brandIds()) {
            promotions.brandGeneratedFolder(brandId).ifPresent(generated -> addPath(folders, generated));
            promotions.brandMaterialFolder(brandId).ifPresent(material -> addPath(folders, material, INFO));
            promotions.brandOrdersFolder(brandId).ifPresent(orders ->
                    ORDER_SUBFOLDERS.forEach(sub -> addPath(folders, orders, sub)));
        }
        return List.copyOf(folders);
    }

    private static void addPath(Set<Path> folders, String location, String... more) {
        try {
            Path path = Path.of(location);
            for (String part : more) path = path.resolve(part);
            folders.add(path);
        } catch (InvalidPathException e) {
            log.warn("Carpeta de trabajo con una ruta no válida: {}", location);
        }
    }

    /** Sin carpetas, nada que comprobar; si falta el latido de hoy en alguna, avisa con el motivo de cada una. */
    static Result evaluate(List<Path> folders, LocalDate today) {
        if (folders.isEmpty()) return new Result("IDLE", "Sin carpetas configuradas");
        List<String> problems = new ArrayList<>();
        for (Path folder : folders) {
            String problem = problemOf(folder, today);
            if (problem != null) problems.add(folder + " (" + problem + ")");
        }
        if (problems.isEmpty()) {
            return new Result("OK", folders.size() == 1 ? "Latido de hoy en 1 carpeta"
                    : "Latido de hoy en " + folders.size() + " carpetas");
        }
        String count = problems.size() == 1 ? "1 carpeta" : problems.size() + " carpetas";
        return new Result("BLOCKED", "Sin latido de hoy en " + count + ": "
                + String.join(" · ", problems.subList(0, Math.min(3, problems.size())))
                + (problems.size() > 3 ? "…" : ""));
    }

    /** Qué le falta a la carpeta para tener latido de hoy, o {@code null} si lo tiene. */
    static @Nullable String problemOf(Path folder, LocalDate today) {
        if (!Files.isDirectory(folder)) return "no accesible";
        Path file = folder.resolve(FILE);
        if (!Files.isRegularFile(file)) return "sin latido";
        try {
            LocalDate written = Files.getLastModifiedTime(file).toInstant().atZone(ZONE).toLocalDate();
            return written.equals(today) ? null : "latido de otro día";
        } catch (IOException e) {
            return "no accesible";
        }
    }
}
