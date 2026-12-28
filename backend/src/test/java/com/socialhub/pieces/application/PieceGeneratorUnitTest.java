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
        /** Fotogramas del último reel: cuántos eran, el primero, el último del cuerpo y el de la tarjeta final. */
        int reelFrames;
        BufferedImage firstFrame, lastBodyFrame, endFrame;
        int bodyFrames;

        @Override
        public SafeProcess.Result run(String operation, List<String> arguments, Duration timeout) throws InterruptedException {
            operations.add(operation);
            calls.add(arguments);
            if (operation.equals("reel")) captureFrames(Path.of(arguments.get(arguments.indexOf("-i") + 1)).getParent());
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

        private void captureFrames(Path dir) {
            try (var list = Files.list(dir)) {
                List<Path> frames = list.filter(f -> f.getFileName().toString().matches("\\d{5}\\.jpg")).sorted().toList();
                reelFrames = frames.size();
                if (bodyFrames == 0) return;
                firstFrame = ImageIO.read(frames.getFirst().toFile());
                lastBodyFrame = ImageIO.read(frames.get(bodyFrames - 1).toFile());
                endFrame = ImageIO.read(frames.get(bodyFrames).toFile());
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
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
        ffmpeg.bodyFrames = 120 + 132;
        PieceBatch batch = generate("""
                {"out": "Semana 2", "leeme": "0_LEEME_semana_2.txt", "titulo_leeme": "EL DELITO",
                 "piezas": [{"tipo": "reel", "nombre": "1_lunes_reel", "dia": "Lun 2 nov 19:00", "img": "material/page 46.png",
                   "gancho": "Frase de 3 segundos", "versos": ["verso uno"],
                   "final": ["El DeLito", "un poema de Lito", "Música: Púa, de Litoques", "Enlace en la bio"],
                   "audio": "material/15 pua.m4a", "audio_inicio": 2, "caption": "Texto del reel"}]}
                """, new ArrayList<>());
        Path out = drive.resolve("Semana 2").toRealPath();
        assertThat(ffmpeg.operations).containsExactly("reel");
        // gancho: 4 s; verso: 4 + 0,045 × 9 letras = 4,405 s; tarjeta final: 5,5 s; todo a 30 fotogramas por segundo
        assertThat(ffmpeg.reelFrames).isEqualTo(120 + 132 + 165);
        List<String> args = ffmpeg.calls.getLast();
        assertThat(args.subList(0, 6)).containsExactly("-y", "-loglevel", "error", "-framerate", "30", "-i");
        assertThat(args).containsSubsequence("-ss", "2.00", "-i").containsSubsequence("-t", "13.90");
        assertThat(args).contains("afade=t=in:d=1.50,afade=t=out:st=10.90:d=3.00", "-shortest");
        assertThat(args).containsSubsequence("-c:a", "aac", "-b:a", "128k");
        assertThat(args.getLast()).endsWith(".mp4");
        assertNoHiddenFiles(out);
        assertThat(out.resolve("1_lunes_reel.mp4")).exists();
        assertSize(out.resolve("1_lunes_reel_portada.jpg"), 1080, 1920);
        assertThat(Files.readString(out.resolve("0_LEEME_semana_2.txt")))
                .contains("Archivos: 1_lunes_reel.mp4, 1_lunes_reel_portada.jpg");
        assertThat(batch.pieces().getFirst().files()).hasSize(2);
    }


    private static final String REEL = """
            {"out": "Semana 2", "leeme": "0_LEEME_semana_2.txt", "titulo_leeme": "EL DELITO",
             "piezas": [{"tipo": "reel", "nombre": "r", "dia": "Lun 2 nov 19:00", "img": "material/page 46.png",
               "gancho": "Frase de 3 segundos", "versos": ["verso uno"],
               "final": ["El DeLito", "un poema de Lito", "Enlace en la bio"],
               AUDIO "caption": "Texto del reel"}]}
            """;

    private List<String> reelArgs(String audio) throws Exception {
        ffmpeg.bodyFrames = 120 + 132;
        generate(REEL.replace("AUDIO", audio), new ArrayList<>());
        return ffmpeg.calls.getLast();
    }

    private static double brightness(BufferedImage img, int x, int y) {
        Color c = new Color(img.getRGB(x, y));
        return c.getRed() + c.getGreen() + c.getBlue();
    }

    @Test
    void theFadeOutGoesAtTheEndOfAnAudioShorterThanTheReel() throws Exception {
        ffmpeg.duration = 5;   // desde el segundo 2 quedan 3 s
        List<String> args = reelArgs("\"audio\": \"material/15 pua.m4a\", \"audio_inicio\": 2,");
        assertThat(args).contains("afade=t=in:d=1.00,afade=t=out:st=2.00:d=1.00");
    }

    @Test
    void anAudioStartPastItsEndFallsBackToTheWholeReel() throws Exception {
        ffmpeg.duration = 1;   // empezar en el 2 deja menos de 0
        List<String> args = reelArgs("\"audio\": \"material/15 pua.m4a\", \"audio_inicio\": 2,");
        assertThat(args).contains("afade=t=in:d=1.50,afade=t=out:st=10.90:d=3.00");
    }

    @Test
    void withoutAudioTheReelHasNoAudioArgumentsPansOverTheImageAndShadesTheText() throws Exception {
        List<String> args = reelArgs("");
        assertThat(args).doesNotContain("-ss", "-shortest", "-af");
        assertThat(args).containsSubsequence("-c:v", "libx264", "-b:v", "950k", "-maxrate", "1200k", "-bufsize", "2000k", "-pix_fmt", "yuv420p");
        // La imagen de prueba va de rojo oscuro (arriba a la izquierda) a claro (abajo a la derecha): al avanzar, el encuadre sube de claridad
        assertThat(brightness(ffmpeg.lastBodyFrame, 40, 100)).isGreaterThan(brightness(ffmpeg.firstFrame, 40, 100) + 5);
        assertThat(brightness(ffmpeg.lastBodyFrame, 1000, 1800)).isGreaterThan(brightness(ffmpeg.firstFrame, 1000, 1800) + 5);
        // Los fotogramas son de 1080×1920 y la tarjeta final también
        assertThat(ffmpeg.firstFrame.getWidth()).isEqualTo(1080);
        assertThat(ffmpeg.firstFrame.getHeight()).isEqualTo(1920);
        assertThat(ffmpeg.endFrame.getHeight()).isEqualTo(1920);
        // La franja del texto (centrada hacia y=1380) queda más oscura que una zona alta sin sombra
        assertThat(brightness(ffmpeg.lastBodyFrame, 40, 1380)).isLessThan(brightness(ffmpeg.lastBodyFrame, 40, 300));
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

    private LoadedSpec load(String specJson) throws Exception {
        Files.writeString(drive.resolve("spec.json"), specJson);
        return reader.load(drive.resolve("spec.json").toString(), List.of(drive.toString()));
    }

    private static String reelWith(String extra) {
        return """
                {"piezas": [{"tipo": "reel", "nombre": "r", "img": "material/page 46.png", "gancho": "Hola", "versos": ["v"],
                 "final": ["fin"], "publicacion": "p1" %s}]}
                """.formatted(extra);
    }

    @Test
    void aSpecMayHaveSixtyPiecesButNotSixtyOne() throws Exception {
        String one = "{\"tipo\": \"comprimir\", \"nombre\": \"n%d\", \"video\": \"material/grande.mp4\"}";
        for (int count : new int[] {60, 61}) {
            StringBuilder json = new StringBuilder("{\"piezas\": [");
            for (int i = 0; i < count; i++) json.append(i > 0 ? "," : "").append(one.formatted(i));
            json.append("]}");
            if (count == 60) assertThat(load(json.toString()).spec().piezas()).hasSize(60);
            else assertThatThrownBy(() -> load(json.toString())).hasMessageContaining("máximo 60");
        }
    }

    @Test
    void anEmptySpecIsRejected() {
        assertThatThrownBy(() -> load("{\"piezas\": []}")).hasMessageContaining("no tiene piezas");
    }

    @Test
    void theSoundOfAPieceIsValidated() throws Exception {
        assertThatThrownBy(() -> load(reelWith(", \"sonido\": {\"modo\": \"raro\"}"))).hasMessageContaining("sonido no válido");
        assertThatThrownBy(() -> load(reelWith(", \"sonido\": {\"modo\": \"litoques_track\"}"))).hasMessageContaining("nombre del tema");
        assertThatThrownBy(() -> load(reelWith(", \"sonido\": {\"modo\": \"network\"}, \"audio\": \"material/15 pua.m4a\"")))
                .hasMessageContaining("usa solo uno");
        String theme200 = "a".repeat(200), theme201 = "a".repeat(201);
        assertThat(load(reelWith(", \"sonido\": {\"modo\": \"network\", \"tema\": \"" + theme200 + "\"}")).spec().piezas()).hasSize(1);
        assertThatThrownBy(() -> load(reelWith(", \"sonido\": {\"modo\": \"network\", \"tema\": \"" + theme201 + "\"}")))
                .hasMessageContaining("200 caracteres");
        assertThat(load(reelWith(", \"sonido\": {\"modo\": \"none\"}")).spec().piezas()).hasSize(1);
    }

    @Test
    void aSoundWithoutPublicationIsLoggedAndNotSaved() throws Exception {
        List<String> log = new ArrayList<>();
        generate("""
                {"piezas": [{"tipo": "reel", "nombre": "r", "img": "material/page 46.png", "gancho": "Hola", "versos": ["v"],
                 "final": ["fin"], "sonido": {"modo": "network"}}]}
                """, log);
        assertThat(log).anyMatch(l -> l.contains("el spec pide sonido pero la pieza no indica «publicacion»"));
        log.clear();
        generate(reelWith(", \"sonido\": {\"modo\": \"network\"}"), log);
        assertThat(log).noneMatch(l -> l.contains("no indica «publicacion»"));
    }

    private void useTracks(LitoquesTracks tracks) {
        var rasterizer = new BatikSvgRasterizer();
        generator = new PieceGenerator(ffmpeg, rasterizer, new SvgTemplateRenderer(rasterizer), brand -> List.of(), tracks);
        reader = new SpecReader(new SpecFileLoader(JsonMapper.builder().build()), generator);
    }

    private static final String PLAIN_REEL = """
            {"tipo": "reel", "nombre": "a", "img": "material/page 46.png", "gancho": "Hola", "versos": ["v"], "final": ["fin"]}""";
    private static final String TRACK_REEL = """
            {"tipo": "reel", "nombre": "b", "img": "material/page 46.png", "gancho": "Hola", "versos": ["v"], "final": ["fin"],
             "publicacion": "p1", "sonido": {"modo": "litoques_track", "tema": "Púa"}}""";

    @Test
    void aLitoquesTrackIsResolvedForTheReelThatAsksForItAndLogged() throws Exception {
        Path mp3 = drive.resolve("material").resolve("pua.mp3");
        Files.write(mp3, new byte[] {1});
        useTracks(name -> mp3);
        List<String> log = new ArrayList<>();
        generate("{\"piezas\": [" + PLAIN_REEL + "," + TRACK_REEL + "]}", log);
        assertThat(log).contains("b: se mezcla el tema «Púa» (pua.mp3)");
        assertThat(log).noneMatch(l -> l.startsWith("a: se mezcla"));
    }

    @Test
    void aLitoquesTrackOnAPieceWithoutVideoIsOnlyNoted() throws Exception {
        useTracks(name -> { throw new AssertionError("no debe buscarse el tema"); });
        List<String> log = new ArrayList<>();
        generate("""
                {"piezas": [{"tipo": "historia", "nombre": "h", "img": "material/page 46.png", "titulo": "T", "texto": "x",
                 "publicacion": "p1", "sonido": {"modo": "litoques_track", "tema": "Púa"}}]}
                """, log);
        assertThat(log).contains("h: el tema de Litoques solo se mezcla en reels y clips; esta pieza («historia») sale sin audio y el sonido queda anotado en la publicación");
    }

    @Test
    void aMissingTrackStopsTheBatchBeforeDrawingAnything() throws Exception {
        useTracks(name -> { throw new IllegalArgumentException("No existe el tema «" + name + "»"); });
        assertThatThrownBy(() -> generate("{\"piezas\": [" + TRACK_REEL + "]}", new ArrayList<>()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("No existe el tema «Púa»");
        assertThat(ffmpeg.operations).isEmpty();
        useTracks(name -> { throw new java.io.UncheckedIOException(new IOException("x")); });
        assertThatThrownBy(() -> generate("{\"piezas\": [" + TRACK_REEL + "]}", new ArrayList<>()))
                .hasMessageContaining("No se puede leer la carpeta de audio de Litoques");
    }
}
