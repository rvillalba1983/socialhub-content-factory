package com.socialhub.pieces.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.socialhub.pieces.adapter.out.svg.BatikSvgRasterizer;
import com.socialhub.pieces.adapter.out.svg.SvgTemplateRenderer;
import com.socialhub.pieces.domain.BrandLook;
import com.socialhub.pieces.domain.PieceBatch;
import com.socialhub.pieces.domain.PieceFiles;
import com.socialhub.pieces.domain.PromoSpec;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Reels y clips con escenas, con un FFmpeg simulado: la validación exacta y lo que se le pide a FFmpeg. */
class PieceScenesUnitTest {

    @TempDir Path drive;
    private final PieceGeneratorUnitTest.FakeFfmpeg ffmpeg = new PieceGeneratorUnitTest.FakeFfmpeg();
    private final List<String> log = new ArrayList<>();
    private PieceGenerator generator;
    private PieceFiles files;

    @BeforeEach
    void setUp() throws Exception {
        var rasterizer = new BatikSvgRasterizer();
        generator = new PieceGenerator(ffmpeg, rasterizer, new SvgTemplateRenderer(rasterizer), brand -> List.of());
        files = new PieceFiles(List.of(drive.toString()), drive);
        Files.createDirectories(drive.resolve("material"));
        BufferedImage image = new BufferedImage(600, 800, BufferedImage.TYPE_INT_RGB);
        ImageIO.write(image, "png", drive.resolve("material/page 12.png").toFile());
        Files.write(drive.resolve("material/tema.mp3"), new byte[] {1});
    }

    private static PromoSpec.Scene scene(double seconds) {
        return new PromoSpec.Scene(null, null, null, seconds, null);
    }

    private static PromoSpec.Scene scene(String img, Map<String, String> fields, double seconds, String transition) {
        return new PromoSpec.Scene(null, fields, img, seconds, transition);
    }

    private static PromoSpec.Piece piece(String type, List<PromoSpec.Scene> scenes) {
        return new PromoSpec.Piece(type, "mi_" + type, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, scenes);
    }

    private static PromoSpec.Piece withExtras(String type, List<PromoSpec.Scene> scenes, String video, String gancho, List<String> versos,
                                              List<String> end, String audio, Double audioStart) {
        return new PromoSpec.Piece(type, "mi_" + type, null, null, null, null, null, null, null, null, null, null, null, gancho, versos,
                end, audio, audioStart, video, null, null, null, null, null, null, null, scenes);
    }

    private void validate(PromoSpec.Piece piece) {
        generator.validate(new PromoSpec("salida", null, null, List.of(piece)), files);
    }

    private PieceBatch run(PromoSpec.Piece piece) throws Exception {
        return generator.generate(new PromoSpec("salida", null, null, List.of(piece)), files, new BrandLook("#7A1F1F", null), log::add,
                p -> {});
    }

    // ---------------------------------------------------------------- validación

    @Test
    void scenesOnlyBelongToReelsAndClips() {
        for (String type : List.of("carrusel", "historia", "cita", "comprimir")) {
            assertThatThrownBy(() -> validate(piece(type, List.of(scene(5)))))
                    .hasMessageContaining("solo se admite en un reel o un clip (no en «" + type + "»)");
        }
        validate(piece("reel", List.of(scene(5))));
        validate(piece("clip", List.of(scene(5))));
    }

    @Test
    void anEmptyListOfScenesIsRejected() {
        assertThatThrownBy(() -> validate(piece("reel", List.of()))).hasMessageContaining("«escenas» está vacío");
    }

    @Test
    void thereAreAtMostTwelveScenes() {
        List<PromoSpec.Scene> twelve = new ArrayList<>();
        for (int i = 0; i < 12; i++) twelve.add(scene(5));
        validate(piece("reel", twelve));
        twelve.add(scene(5));
        assertThatThrownBy(() -> validate(piece("reel", twelve))).hasMessageContaining("demasiadas escenas (13): el máximo es 12");
    }

    @Test
    void eachSceneLastsBetweenOneAndThirtySeconds() {
        validate(piece("reel", List.of(scene(1))));
        validate(piece("reel", List.of(scene(30))));
        for (double bad : new double[] {0.99, 30.01, 0, -1, Double.NaN}) {
            assertThatThrownBy(() -> validate(piece("reel", List.of(scene(5), scene(bad)))))
                    .as("duración " + bad).hasMessageContaining("la escena 2 tiene que durar entre 1 y 30 segundos");
        }
    }

    @Test
    void theScenesAddUpToNinetySecondsAtMost() {
        validate(piece("reel", List.of(scene(30), scene(30), scene(30))));
        assertThatThrownBy(() -> validate(piece("reel", List.of(scene(30), scene(30), scene(30), scene(1)))))
                .hasMessageContaining("suman 91 segundos: el máximo es 90");
        assertThatThrownBy(() -> validate(piece("reel", List.of(scene(30), scene(30), scene(30.0), scene(1.5)))))
                .hasMessageContaining("suman 91.50 segundos");
    }

    @Test
    void onlyCutAndFadeAreValidTransitions() {
        validate(piece("reel", List.of(scene(null, null, 5, null), scene(null, null, 5, "corte"), scene(null, null, 5, "fundido"))));
        assertThatThrownBy(() -> validate(piece("reel", List.of(scene(5), scene(null, null, 5, "zoom")))))
                .hasMessageContaining("la transición «zoom» de la escena 2 no vale: usa corte o fundido");
    }

    @Test
    void theFieldsOfASceneAreCheckedWithTheirOwnLocation() {
        Map<String, String> bad = Map.of("Titulo", "x");
        assertThatThrownBy(() -> validate(piece("reel", List.of(scene(5), scene(null, bad, 5, null)))))
                .hasMessageContaining("«Titulo» (en «escenas[2].campos»)");
        Map<String, String> many = new java.util.HashMap<>();
        for (int i = 0; i < 41; i++) many.put("c" + i, "x");
        assertThatThrownBy(() -> validate(piece("reel", List.of(scene(null, many, 5, null)))))
                .hasMessageContaining("«escenas[1].campos» tiene más de 40 campos");
        Map<String, String> forty = new java.util.HashMap<>();
        for (int i = 0; i < 40; i++) forty.put("c" + i, "x");
        validate(piece("reel", List.of(scene(null, forty, 5, null))));
    }

    @Test
    void aSceneImageMustExist() {
        assertThatThrownBy(() -> validate(piece("reel", List.of(scene("material/no existe.png", null, 5, null)))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> validate(piece("clip", List.of(scene("material/no existe.png", null, 5, null)))))
                .isInstanceOf(IllegalArgumentException.class);
        validate(piece("reel", List.of(scene("material/page 12.png", null, 5, null))));
        validate(piece("clip", List.of(scene("material/page 12.png", null, 5, null))));
        validate(piece("reel", List.of(scene("  ", null, 5, null))));
    }

    // ---------------------------------------------------------------- generación

    @Test
    void aReelOfThreeScenesEncodesEachOneJoinsThemAndLeavesACover() throws Exception {
        PieceBatch batch = run(piece("reel", List.of(scene("material/page 12.png", Map.of("titulo", "Uno"), 2, null),
                scene(null, Map.of("titulo", "Dos", "texto", "Un verso"), 3, "fundido"),
                scene("material/page 12.png", null, 4, "fundido"))));
        assertThat(ffmpeg.operations).containsExactly("scene", "scene", "scene", "concat");
        // Entrada solo desde la segunda y salida solo hasta la penúltima, y solo si la siguiente es un fundido
        assertThat(filter(0)).isEqualTo("fade=t=out:st=1.60:d=0.40,format=yuv420p");
        assertThat(filter(1)).isEqualTo("fade=t=in:st=0:d=0.40,fade=t=out:st=2.60:d=0.40,format=yuv420p");
        assertThat(filter(2)).isEqualTo("fade=t=in:st=0:d=0.40,format=yuv420p");
        assertThat(ffmpeg.calls.get(0)).containsSubsequence("-t", "2.00").contains("-an");
        assertThat(ffmpeg.calls.get(1)).containsSubsequence("-t", "3.00");
        assertThat(ffmpeg.calls.get(2)).containsSubsequence("-t", "4.00");
        List<Path> out = batch.pieces().getFirst().files();
        assertThat(out).hasSize(2);
        assertThat(out.get(0).getFileName().toString()).isEqualTo("mi_reel.mp4");
        BufferedImage cover = ImageIO.read(out.get(1).toFile());
        assertThat(cover.getWidth()).isEqualTo(1080);
        assertThat(cover.getHeight()).isEqualTo(1920);
        assertThat(batch.pieces().getFirst().sources()).hasSize(2);
        assertThat(notices()).isEmpty();
        try (Stream<Path> list = Files.list(batch.outputDir())) {
            assertThat(list.map(f -> f.getFileName().toString())).containsExactlyInAnyOrder("mi_reel.mp4", "mi_reel_portada.jpg");
        }
    }

    private String filter(int call) {
        List<String> args = ffmpeg.calls.get(call);
        return args.get(args.indexOf("-vf") + 1);
    }

    @Test
    void aSingleSceneHasNoFades() throws Exception {
        run(piece("reel", List.of(scene(null, null, 2, "fundido"))));
        assertThat(filter(0)).isEqualTo("format=yuv420p");
    }

    @Test
    void aClipOfScenesHasNoCover() throws Exception {
        PieceBatch batch = run(piece("clip", List.of(scene(2), scene(2))));
        assertThat(batch.pieces().getFirst().files()).hasSize(1);
        assertThat(batch.pieces().getFirst().files().getFirst().getFileName().toString()).isEqualTo("mi_clip.mp4");
        assertThat(batch.pieces().getFirst().sources()).hasSize(1);
    }

    private List<String> notices() {
        return log.stream().filter(l -> l.contains("se ignoran")).toList();
    }

    @Test
    void theFieldsOfTheVideoThatScenesReplaceAreIgnoredWithANotice() throws Exception {
        run(withExtras("reel", List.of(scene(2)), null, "Gancho", null, null, null, null));
        assertThat(notices()).containsExactly("mi_reel: con «escenas» se ignoran «video», «gancho», «versos» y «final»");
        log.clear();
        run(withExtras("reel", List.of(scene(2)), null, null, List.of("v"), null, null, null));
        assertThat(notices()).hasSize(1);
        log.clear();
        run(withExtras("reel", List.of(scene(2)), null, null, null, List.of("f"), null, null));
        assertThat(notices()).hasSize(1);
        log.clear();
        run(withExtras("reel", List.of(scene(2)), "material/tema.mp3", null, null, null, null, null));
        assertThat(notices()).hasSize(1);
        log.clear();
        run(withExtras("reel", List.of(scene(2)), null, null, List.of(), List.of(), null, null));
        assertThat(notices()).isEmpty();
        run(withExtras("reel", List.of(scene(2)), "  ", " ", null, null, null, null));
        assertThat(notices()).isEmpty();
    }

    @Test
    void theAudioOfThePieceIsMixedIntoTheJoinedVideo() throws Exception {
        run(withExtras("reel", List.of(scene(2), scene(2)), null, null, null, null, "material/tema.mp3", null));
        assertThat(ffmpeg.operations).containsExactly("scene", "scene", "concat", "audio");
        assertThat(ffmpeg.calls.getLast()).containsSubsequence("-ss", "0.00");
        ffmpeg.operations.clear();
        ffmpeg.calls.clear();
        run(withExtras("clip", List.of(scene(2), scene(2)), null, null, null, null, "material/tema.mp3", 2.5));
        assertThat(ffmpeg.operations).containsExactly("scene", "scene", "concat", "audio");
        assertThat(ffmpeg.calls.getLast()).containsSubsequence("-ss", "2.50");
    }

    @Test
    void aSceneWithoutImageAndTextsIsADrawnBackgroundOfTheStorySize() throws Exception {
        PieceBatch batch = run(piece("reel", List.of(scene(2))));
        BufferedImage cover = ImageIO.read(batch.pieces().getFirst().files().get(1).toFile());
        assertThat(cover.getWidth()).isEqualTo(1080);
        assertThat(cover.getHeight()).isEqualTo(1920);
        assertThat(log).anyMatch(l -> l.contains("mi_reel · escena 1: sin imagen, se usa un fondo con el color de la marca"));
    }

    @Test
    void theTitleAndTheTextOfASceneAreDrawnOverItsImage() throws Exception {
        BufferedImage plain = cover(scene("material/page 12.png", null, 2, null));
        BufferedImage titled = cover(scene("material/page 12.png", Map.of("titulo", "Una pregunta"), 2, null));
        assertThat(different(plain, titled)).as("el título cambia la imagen").isTrue();
        BufferedImage both = cover(scene("material/page 12.png", Map.of("titulo", "Una pregunta", "texto", "Un verso"), 2, null));
        assertThat(different(titled, both)).as("el texto cambia la imagen").isTrue();
        BufferedImage blank = cover(scene("material/page 12.png", Map.of("titulo", " ", "texto", ""), 2, null));
        assertThat(different(plain, blank)).as("campos en blanco no dibujan nada").isFalse();
    }

    private BufferedImage cover(PromoSpec.Scene scene) throws Exception {
        return ImageIO.read(run(piece("reel", List.of(scene))).pieces().getFirst().files().get(1).toFile());
    }

    private static boolean different(BufferedImage a, BufferedImage b) {
        for (int y = 0; y < a.getHeight(); y += 4) {
            for (int x = 0; x < a.getWidth(); x += 4) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) return true;
            }
        }
        return false;
    }
}
