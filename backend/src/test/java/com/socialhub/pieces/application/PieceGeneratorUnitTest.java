package com.socialhub.pieces.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.socialhub.pieces.adapter.out.files.SpecFileLoader;
import com.socialhub.pieces.adapter.out.svg.BatikSvgRasterizer;
import com.socialhub.pieces.adapter.out.svg.SvgTemplateRenderer;
import com.socialhub.pieces.domain.BrandLook;
import com.socialhub.pieces.domain.LoadedSpec;
import com.socialhub.pieces.domain.PieceBatch;
import com.socialhub.pieces.domain.PromoSpec;
import com.socialhub.tools.Ffmpeg;
import com.socialhub.platform.process.SafeProcess;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

/** El generador de piezas con un FFmpeg simulado (escribe un archivo pequeño donde se le pide): imágenes reales, vídeo de mentira. */
class PieceGeneratorUnitTest {

    /** Un FFmpeg que no codifica: apunta cada llamada y deja un archivo mínimo en la ruta de salida (el último argumento). */
    static final class FakeFfmpeg implements Ffmpeg {
        final List<List<String>> calls = new ArrayList<>();
        final List<String> operations = new ArrayList<>();
        double duration = 20;

        @Override
        public SafeProcess.Result run(String operation, List<String> arguments, Duration timeout) throws InterruptedException {
            operations.add(operation);
            calls.add(arguments);
            if (operation.equals("scene") && !Files.exists(Path.of(arguments.get(arguments.indexOf("-i") + 1)))) {
                throw new IllegalStateException("FFmpeg no encuentra la imagen de la escena");
            }
            try {
                Files.write(Path.of(arguments.getLast()), new byte[] {1, 2, 3});
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            return null;
        }

        @Override public double probeDuration(Path media) { return duration; }

        @Override public Optional<VideoInfo> probeVideo(Path media, Duration timeout) { return Optional.of(new VideoInfo(true, true, 1080, 1920)); }
    }

    @TempDir Path drive;

    private final FakeFfmpeg ffmpeg = new FakeFfmpeg();
    private PieceGenerator generator;
    private SpecReader reader;
    private final BrandLook look = new BrandLook("#B22222", null);

    @BeforeEach
    void setUp() throws Exception {
        var rasterizer = new BatikSvgRasterizer();
        generator = new PieceGenerator(ffmpeg, rasterizer, new SvgTemplateRenderer(rasterizer), brand -> List.of());
        reader = new SpecReader(new SpecFileLoader(JsonMapper.builder().build()), generator);
        Path media = Files.createDirectories(drive.resolve("material"));
        image(media.resolve("page 46.png"), 1600, 1200);
        image(media.resolve("page 04.jpg"), 1000, 1500);
        Files.write(media.resolve("15 pua.m4a"), new byte[] {1});
        Files.write(media.resolve("video.mp4"), new byte[] {1});
        Files.write(media.resolve("grande.mp4"), new byte[10_000_000]);
    }

    private static void image(Path file, int w, int h) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(180, 60, 40), w, h, new Color(250, 230, 200)));
        g.fillRect(0, 0, w, h);
        g.setColor(Color.WHITE);
        g.fillOval(w / 3, h / 3, w / 3, h / 3);
        g.dispose();
        ImageIO.write(img, file.toString().endsWith(".png") ? "png" : "jpg", file.toFile());
    }

    private PieceBatch generate(String specJson, List<String> log) throws Exception {
        Files.writeString(drive.resolve("spec.json"), specJson);
        LoadedSpec loaded = reader.load(drive.resolve("spec.json").toString(), List.of(drive.toString()));
        return generator.generate(loaded.spec(), loaded.files(), look, log::add, p -> {});
    }

    private static void assertNoHiddenFiles(Path dir) throws IOException {
        try (var files = Files.list(dir)) {
            assertThat(files.map(f -> f.getFileName().toString())).noneMatch(n -> n.startsWith("."));
        }
    }

    private static void assertSize(Path image, int w, int h) throws Exception {
        BufferedImage img = ImageIO.read(image.toFile());
        assertThat(img).as(image.toString()).isNotNull();
        assertThat(img.getWidth()).isEqualTo(w);
        assertThat(img.getHeight()).isEqualTo(h);
    }

    private static final String CAROUSEL = """
            {"out": "Semana 2", "leeme": "0_LEEME_semana_2.txt", "titulo_leeme": "EL DELITO - SEMANA 2",
             "piezas": [
              {"tipo": "carrusel", "nombre": "2_miercoles_carrusel", "dia": "Mie 4 nov 19:00", "publicacion": "pub-1",
               "slides": [{"img": "material/page 46.png", "texto": "Un verso largo que tiene que partirse en varias líneas para caber", "titulo": "Con púa", "crop": [0.5, 0.3]},
                          {"img": "material/page 04.jpg", "texto": "Otro verso"}],
               "cierre": {"img": "material/page 04.jpg", "lineas": ["El DeLito", "30 poemas que se leen… y se juegan", "Enlace en la bio"]},
               "caption": "Texto del carrusel", "hashtags": "#poesia #granada"}]}
            """;

    private static final String COMPRESS = """
            {"out": "Semana 2", "leeme": "0_LEEME_semana_2.txt", "titulo_leeme": "EL DELITO - SEMANA 2",
             "piezas": [{"tipo": "comprimir", "nombre": "Cuento_10MB", "dia": "Lun 2 nov 19:00", "video": "material/grande.mp4", "caption": "Texto del vídeo"}]}
            """;

    @Test
    void aCarouselMakesOneImagePerSlideAndTheClosingOne() throws Exception {
        List<String> log = new ArrayList<>();
        PieceBatch batch = generate(CAROUSEL, log);
        Path out = drive.resolve("Semana 2").toRealPath();
        assertThat(batch.outputDir()).isEqualTo(out);
        assertThat(log).hasSize(1);
        for (int i = 1; i <= 3; i++) assertSize(out.resolve("2_miercoles_carrusel_" + i + ".jpg"), 1080, 1350);
        assertThat(batch.pieces().getFirst().publication()).isEqualTo("pub-1");
        String readme = Files.readString(out.resolve("0_LEEME_semana_2.txt"));
        assertThat(readme).startsWith("EL DELITO - SEMANA 2").contains("Mie 4 nov 19:00 - CARRUSEL - 2_miercoles_carrusel")
                .contains("Texto del carrusel").contains("#poesia #granada");
    }

    @Test
    void aStoryIs1080By1920() throws Exception {
        PieceBatch batch = generate("""
                {"piezas": [{"tipo": "historia", "nombre": "4_martes_historia", "img": "material/page 46.png",
                 "titulo": "Pregunta grande", "texto": "frase pequeña", "cta": "Enlace en la bio"}]}
                """, new ArrayList<>());
        assertSize(drive.resolve("salida").toRealPath().resolve("4_martes_historia.jpg"), 1080, 1920);
        assertThat(batch.pieces().getFirst().publication()).isNull();
        assertThat(batch.readme()).isNull();
    }

    @Test
    void aReelAsksFfmpegForTheVideoAndLeavesACover() throws Exception {
        PieceBatch batch = generate("""
                {"out": "Semana 2", "leeme": "0_LEEME_semana_2.txt", "titulo_leeme": "EL DELITO",
                 "piezas": [{"tipo": "reel", "nombre": "1_lunes_reel", "dia": "Lun 2 nov 19:00", "img": "material/page 46.png",
                   "gancho": "Frase de 3 segundos", "versos": ["verso uno"],
                   "final": ["El DeLito", "un poema de Lito", "Música: Púa, de Litoques", "Enlace en la bio"],
                   "audio": "material/15 pua.m4a", "audio_inicio": 2, "caption": "Texto del reel"}]}
                """, new ArrayList<>());
        Path out = drive.resolve("Semana 2").toRealPath();
        assertThat(ffmpeg.operations).containsExactly("reel");
        assertNoHiddenFiles(out);
        assertThat(out.resolve("1_lunes_reel.mp4")).exists();
        assertSize(out.resolve("1_lunes_reel_portada.jpg"), 1080, 1920);
        assertThat(Files.readString(out.resolve("0_LEEME_semana_2.txt")))
                .contains("Archivos: 1_lunes_reel.mp4, 1_lunes_reel_portada.jpg");
        assertThat(batch.pieces().getFirst().files()).hasSize(2);
    }

    @Test
    void aClipCutsTheVideoWithFfmpeg() throws Exception {
        generate("""
                {"piezas": [{"tipo": "clip", "nombre": "story_dia5", "video": "material/video.mp4", "inicio": 1, "duracion": 5,
                  "texto": "Escúchalo: enlace en la bio"}]}
                """, new ArrayList<>());
        assertThat(ffmpeg.operations).containsExactly("clip");
        assertThat(ffmpeg.calls.getFirst()).containsSubsequence("-ss", "1.00", "-t", "5.00");
        assertNoHiddenFiles(drive.resolve("salida").toRealPath());
        assertThat(drive.resolve("salida").toRealPath().resolve("story_dia5.mp4")).exists();
    }

    @Test
    void aBigVideoIsRecompressedWithABitrateThatFitsItsDuration() throws Exception {
        generate(COMPRESS, new ArrayList<>());
        assertThat(ffmpeg.operations).containsExactly("fit-size");
        List<String> args = ffmpeg.calls.getFirst();
        // 20 s: (9,5 MB · 8 · 0,92 / 20 s − 128 kbit/s) ≈ 3368 kbit/s de vídeo
        assertThat(args).contains("-b:v", "3368k").contains("-maxrate", "4210k").contains("-bufsize", "6736k");
        assertThat(drive.resolve("Semana 2").toRealPath().resolve("Cuento_10MB.mp4")).exists();
    }

    @Test
    void aSecondRunNeverOverwritesAndLeavesNoTemporaryFiles() throws Exception {
        generate(COMPRESS, new ArrayList<>());
        Path out = drive.resolve("Semana 2").toRealPath();
        long before = Files.getLastModifiedTime(out.resolve("Cuento_10MB.mp4")).toMillis();
        generate(COMPRESS, new ArrayList<>());
        assertThat(out.resolve("Cuento_10MB_2.mp4")).exists();
        assertThat(out.resolve("0_LEEME_semana_2_2.txt")).exists();
        assertThat(Files.getLastModifiedTime(out.resolve("Cuento_10MB.mp4")).toMillis()).isEqualTo(before);
        try (var files = Files.list(out)) {
            assertThat(files.map(f -> f.getFileName().toString())).containsExactlyInAnyOrder(
                    "Cuento_10MB.mp4", "Cuento_10MB_2.mp4", "0_LEEME_semana_2.txt", "0_LEEME_semana_2_2.txt");
        }
    }

    @Test
    void aVideoThatCannotBeFittedUnderTheLimitIsRejected() throws Exception {
        ffmpeg.duration = 600;
        assertThatThrownBy(() -> generate(COMPRESS, new ArrayList<>()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("demasiado largo");
        assertThat(ffmpeg.operations).isEmpty();
    }

    @Test
    void aSmallVideoIsCopiedWithoutRecompressing() throws Exception {
        generate("{\"piezas\":[{\"tipo\":\"comprimir\",\"nombre\":\"x\",\"video\":\"material/video.mp4\"}]}", new ArrayList<>());
        assertThat(ffmpeg.operations).isEmpty();
        assertThat(drive.resolve("salida").toRealPath().resolve("x.mp4")).exists();
    }

    @Test
    void aPieceWithoutItsFieldsIsRejectedBeforeDrawing() {
        assertThatThrownBy(() -> generate("{\"piezas\":[{\"tipo\":\"historia\",\"nombre\":\"x\"}]}", new ArrayList<>()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Pieza «x»");
        assertThat(drive.resolve("salida")).doesNotExist();
    }
}
