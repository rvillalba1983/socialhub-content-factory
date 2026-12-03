package com.socialhub.tools.adapter.out.ffmpeg;

import com.socialhub.platform.AppPaths;
import com.socialhub.platform.process.ProcessFailedException;
import com.socialhub.platform.process.SafeProcess;
import com.socialhub.tools.domain.LocalTool;
import com.socialhub.tools.domain.ProbedVideo;
import com.socialhub.tools.domain.ToolCheck;
import com.socialhub.tools.domain.VideoProcessor;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.bytedeco.javacpp.Loader;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * FFmpeg incluido en la aplicación (librería bytedeco, variante GPL con H.264). El ejecutable se descomprime la
 * primera vez en la carpeta de datos ({@code runtime/javacpp}).
 */
@Slf4j
@Component
public class FfmpegTool implements LocalTool, VideoProcessor {

    private final SafeProcess process;
    private final Path cacheDir;
    private volatile @Nullable Path executable;

    public FfmpegTool(SafeProcess process, AppPaths paths) {
        this.process = process;
        this.cacheDir = paths.runtime().resolve("javacpp");
    }

    @Override public String id() { return "ffmpeg"; }
    @Override public String name() { return "FFmpeg"; }
    @Override public String description() { return "Vídeo: recorte, compresión, montaje y audio"; }
    @Override public String license() { return "GPL (incluido con la aplicación)"; }
    @Override public List<String> capabilities() { return List.of("reel", "clip", "comprimir"); }

    /**
     * Ruta del ejecutable incluido. Solo se extrae la carpeta con el programa y sus bibliotecas; no se cargan las
     * bibliotecas JNI en la JVM (no hacen falta y pueden fallar si al sistema le faltan dependencias de dispositivos).
     */
    @Override
    public synchronized Path executable() {
        if (executable == null) {
            System.setProperty("org.bytedeco.javacpp.cachedir", cacheDir.toString());
            String folder = "/org/bytedeco/ffmpeg/" + Loader.getPlatform() + "-gpl/";
            String name = Loader.getPlatform().startsWith("windows") ? "ffmpeg.exe" : "ffmpeg";
            try {
                File[] dirs = Loader.cacheResources(FfmpegTool.class, folder);
                if (dirs.length == 0) throw new IllegalStateException("No hay FFmpeg incluido para " + Loader.getPlatform());
                Path exe = dirs[0].toPath().resolve(name);
                makeExecutable(exe);
                makeExecutable(exe.resolveSibling(name.replace("ffmpeg", "ffprobe")));
                executable = exe;
            } catch (IOException e) {
                throw new UncheckedIOException("No se pudo extraer FFmpeg", e);
            }
            log.info("FFmpeg incluido en {}", executable);
        }
        return executable;
    }

    /** Ejecuta FFmpeg con argumentos ya validados por quien lo llama. */
    @Override
    public SafeProcess.Result run(String operation, List<String> arguments, Duration timeout) throws InterruptedException {
        return process.run("ffmpeg", operation, executable(), arguments, null, timeout);
    }

    private static void makeExecutable(Path file) {
        if (!Files.isRegularFile(file)) throw new IllegalStateException("Falta " + file);
        if (!Files.isExecutable(file) && !file.toFile().setExecutable(true)) {
            throw new IllegalStateException("No se puede ejecutar " + file);
        }
    }

    /** Ruta de ffprobe, que va junto a ffmpeg. */
    @Override
    public Path ffprobe() {
        Path exe = executable();
        return exe.resolveSibling(exe.getFileName().toString().replace("ffmpeg", "ffprobe"));
    }

    /** Duración en segundos de un audio o vídeo, con ffprobe. */
    @Override
    public double probeDuration(Path media) throws InterruptedException {
        String out = process.run("ffprobe", "duration", ffprobe(),
                List.of("-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", media.toString()),
                null, Duration.ofSeconds(60)).output().strip();
        try {
            return out.isEmpty() ? 0 : Double.parseDouble(out.lines().findFirst().orElse("0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Tamaño de la primera pista de vídeo, con ffprobe, ya con la rotación aplicada (si el vídeo está girado ±90º se
     * intercambian ancho y alto). Un archivo que ffprobe no lee (termina con código distinto de 0) es «no legible»; si no
     * se pudo lanzar o se agotó el plazo no se sabe nada y se devuelve vacío.
     */
    @Override
    public Optional<ProbedVideo> probeVideo(Path media, Duration timeout) throws InterruptedException {
        String out;
        try {
            out = process.run("ffprobe", "video", ffprobe(),
                    List.of("-v", "error", "-select_streams", "v:0", "-show_entries",
                            "stream=width,height:stream_tags=rotate:stream_side_data=rotation", "-of", "default=nw=1",
                            media.toString()), null, timeout).output();
        } catch (InterruptedException e) {
            throw e;
        } catch (ProcessFailedException e) {
            Integer code = e.exitCode();
            if (code != null && code != 0) return Optional.of(new ProbedVideo(false, false, 0, 0));
            log.warn("No se pudo comprobar el vídeo {}: {}", media.getFileName(), e.getMessage());
            return Optional.empty();
        } catch (RuntimeException e) {
            log.warn("No se pudo comprobar el vídeo {}: {}", media.getFileName(), e.getMessage());
            return Optional.empty();
        }
        int width = 0, height = 0;
        double rotation = 0;
        for (String line : out.lines().toList()) {
            int eq = line.indexOf('=');
            if (eq < 0) continue;
            String key = line.substring(0, eq).strip(), value = line.substring(eq + 1).strip();
            try {
                switch (key) {
                    case "width" -> { if (width == 0) width = Integer.parseInt(value); }
                    case "height" -> { if (height == 0) height = Integer.parseInt(value); }
                    case "TAG:rotate", "rotation" -> { if (rotation == 0) rotation = Double.parseDouble(value); }
                    default -> { }
                }
            } catch (NumberFormatException e) {
                // valor ilegible (por ejemplo «N/A»): se ignora
            }
        }
        if (width <= 0 || height <= 0) return Optional.of(new ProbedVideo(true, false, 0, 0));
        long turns = Math.abs(Math.round(rotation / 90.0));
        if (turns % 2 == 1) return Optional.of(new ProbedVideo(true, true, height, width));
        return Optional.of(new ProbedVideo(true, true, width, height));
    }

    @Override
    public ToolCheck check() throws InterruptedException {
        try {
            String output = run("version", List.of("-hide_banner", "-version"), Duration.ofSeconds(30)).output();
            String first = output.lines().findFirst().orElse("FFmpeg").replaceFirst("\\s+Copyright.*$", "");
            boolean h264 = output.contains("--enable-libx264");
            return new ToolCheck(h264, h264 ? first : first + " · sin H.264");
        } catch (InterruptedException e) {
            throw e;
        } catch (RuntimeException | LinkageError e) {
            return new ToolCheck(false, "No funciona: " + e.getMessage());
        }
    }
}
