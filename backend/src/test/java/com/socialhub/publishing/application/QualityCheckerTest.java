package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.promotion.PromotionQueries.QualityRules;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationStatus;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class QualityCheckerTest {

    @TempDir Path dir;

    private static final QualityRules IDENTITY = new QualityRules(List.of("Compra ya"),
            "Comenta DELITO y te mando el enlace", "#eldelito #poesia");

    private static Publication pub(Platform platform, String type, String caption, String hashtags) {
        return Publication.builder().id("p1").promotionId("promo").platform(platform).type(type).title("Poema")
                .scheduledOn(LocalDate.of(2030, 1, 1)).scheduledTime(LocalTime.NOON).status(PublicationStatus.DRAFT)
                .caption(caption).hashtags(hashtags).build();
    }

    private String image(String name, int w, int h, String format) throws Exception {
        Path file = dir.resolve(name);
        ImageIO.write(new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB), format, file.toFile());
        return file.toString();
    }

    @Test
    void aGoodPostHasNoIssues() throws Exception {
        var p = pub(Platform.INSTAGRAM, "Carrusel", "Un poema. Comenta delito y te mando el enlace 📩", "#ElDeLito #poesia #libros");
        var issues = QualityChecker.check(p, List.of(image("a.jpg", 1080, 1350, "jpg"), image("b.jpg", 1080, 1080, "jpg")),
                IDENTITY, Map.of("p2", "Otro texto"));
        assertThat(issues).isEmpty();
    }

    @Test
    void textAndIdentityProblems() {
        var p = pub(Platform.INSTAGRAM, "Reel", "¡Cómpra YA el libro!", "#poesiaviva");
        var issues = QualityChecker.check(p, List.of(), IDENTITY, Map.of("p2", "¡Compra ya   el libro!"));
        assertThat(issues).containsKeys("FORBIDDEN:compra ya", "CTA_MISSING", "HASHTAG_MISSING:#eldelito",
                "HASHTAG_MISSING:#poesia", "DUPLICATE:p2", "FILES_MISSING");
        assertThat(issues).doesNotContainKey("TEXT_MISSING");
    }

    @Test
    void anyOfTheBrandsCallToActionFormulationsIsEnough() throws Exception {
        var several = new QualityRules(List.of(), "Comenta DELITO y te mando el enlace\n  Busca a Lito y a Pachi en la ilustración \n", "");
        var one = pub(Platform.INSTAGRAM, "Carrusel", "Un poema. Busca a Lito y a Pachi en la ilustración.", "#poesia");
        var none = pub(Platform.INSTAGRAM, "Carrusel", "Un poema sin más.", "#poesia");
        List<String> file = List.of(image("a.jpg", 1080, 1350, "jpg"), image("b.jpg", 1080, 1080, "jpg"));

        assertThat(QualityChecker.callToActionOptions(several.callToAction())).containsExactly(
                "Comenta DELITO y te mando el enlace", "Busca a Lito y a Pachi en la ilustración");
        assertThat(QualityChecker.check(one, file, several, Map.of())).isEmpty();
        assertThat(QualityChecker.check(none, file, several, Map.of()).get("CTA_MISSING"))
                .contains("Falta una de las llamadas a la acción").contains("Comenta DELITO").contains("Busca a Lito");
    }

    @Test
    void storiesDoNotNeedTextButMustBeVertical() throws Exception {
        var p = pub(Platform.INSTAGRAM, "Historia", null, null);
        var issues = QualityChecker.check(p, List.of(image("h.jpg", 1080, 1350, "jpg")), IDENTITY, Map.of());
        assertThat(issues.keySet()).containsExactly("IMAGE_RATIO:" + dir.resolve("h.jpg"));
        assertThat(QualityChecker.check(p, List.of(image("v.jpg", 1080, 1920, "jpg")), IDENTITY, Map.of())).isEmpty();
    }

    @Test
    void platformLimits() throws Exception {
        String longText = "a".repeat(2190) + " Comenta DELITO y te mando el enlace";
        var p = pub(Platform.INSTAGRAM, "Publicación", longText, "#eldelito #poesia");
        String png = image("x.png", 1080, 1080, "png");
        String wide = image("w.jpg", 2000, 500, "jpg");
        var issues = QualityChecker.check(p, List.of(png, wide, dir.resolve("falta.jpg").toString()), IDENTITY, Map.of());
        assertThat(issues).containsKeys("TEXT_TOO_LONG", "FILE_FORMAT:" + png, "IMAGE_RATIO:" + wide,
                "FILE_MISSING:" + dir.resolve("falta.jpg"));
        // En TikTok el PNG sí vale
        var tiktok = pub(Platform.TIKTOK, "Carrusel", "Texto. Comenta DELITO y te mando el enlace", "#eldelito #poesia");
        String v1 = image("t1.png", 1080, 1920, "png");
        String v2 = image("t2.png", 1080, 1920, "png");
        assertThat(QualityChecker.check(tiktok, List.of(v1, v2), IDENTITY, Map.of())).isEmpty();
        Path video = Files.writeString(dir.resolve("clip.mp4"), "x");
        assertThat(QualityChecker.check(tiktok, List.of(v1, video.toString()), IDENTITY, Map.of())).containsKey("CAROUSEL_MIX");
        assertThat(QualityChecker.check(pub(Platform.INSTAGRAM, "Reel", "x Comenta DELITO y te mando el enlace", "#eldelito #poesia"),
                List.of(v1), IDENTITY, Map.of())).containsKey("VIDEO_MISSING");
    }

    // ---------------------------------------------------------------- Vídeos de TikTok (hallazgo 23-23)

    @Test
    void tiktokVideosAreCheckedForReadabilityImageAndRatio() throws Exception {
        var tiktok = pub(Platform.TIKTOK, "Reel", "Texto. Comenta DELITO y te mando el enlace", "#eldelito #poesia");
        String video = Files.writeString(dir.resolve("v.mp4"), "x").toString();
        String key = video;
        java.util.function.Function<Path, java.util.Optional<com.socialhub.publishing.domain.VideoInfo>> seen =
                f -> java.util.Optional.of(new com.socialhub.publishing.domain.VideoInfo(true, true, 1080, 1920));
        assertThat(QualityChecker.check(tiktok, List.of(video), IDENTITY, Map.of(), seen)).isEmpty();

        var wide = QualityChecker.check(tiktok, List.of(video), IDENTITY, Map.of(),
                f -> java.util.Optional.of(new com.socialhub.publishing.domain.VideoInfo(true, true, 1920, 1080)));
        assertThat(wide.get("VIDEO_RATIO:" + key)).contains("1920×1080").contains("9:16");
        var noImage = QualityChecker.check(tiktok, List.of(video), IDENTITY, Map.of(),
                f -> java.util.Optional.of(new com.socialhub.publishing.domain.VideoInfo(true, false, 0, 0)));
        assertThat(noImage.get("VIDEO_NO_IMAGE:" + key)).contains("no tiene imagen");
        var broken = QualityChecker.check(tiktok, List.of(video), IDENTITY, Map.of(),
                f -> java.util.Optional.of(new com.socialhub.publishing.domain.VideoInfo(false, false, 0, 0)));
        assertThat(broken.get("VIDEO_UNREADABLE:" + key)).contains("No se puede leer el vídeo");
        // Si no se puede mirar (sin ffprobe) no se avisa de lo que no se sabe; y en Instagram no se mira
        assertThat(QualityChecker.check(tiktok, List.of(video), IDENTITY, Map.of())).isEmpty();
        var instagram = pub(Platform.INSTAGRAM, "Reel", "Texto. Comenta DELITO y te mando el enlace", "#eldelito #poesia");
        assertThat(QualityChecker.check(instagram, List.of(video), IDENTITY, Map.of(),
                f -> { throw new AssertionError("no se mira"); })).isEmpty();
    }

    // ---------------------------------------------------------------- Límites exactos (mutantes vivos)

    private static final String GOOD_TEXT = "Un poema. Comenta DELITO y te mando el enlace";
    private static final String GOOD_TAGS = "#eldelito #poesia";

    /** Un archivo de este tamaño sin escribir sus bytes, para probar los límites: en Linux y macOS ocupa casi nada (disperso); en Windows puede reservar el espacio. */
    private String sized(String name, long bytes) throws IOException {
        Path file = dir.resolve(name);
        try (var raf = new RandomAccessFile(file.toFile(), "rw")) {
            raf.setLength(bytes);
        }
        return file.toString();
    }

    /** Rutas de archivos que no existen: cuentan para los límites de número sin tocar el disco. */
    private List<String> missingFiles(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> dir.resolve("c" + i + ".jpg").toString()).toList();
    }

    @Test
    void theLengthLimitCountsTheTextTheSeparatorAndTheHashtags() {
        var none = new QualityRules(List.of(), "", "");
        String text = "a".repeat(2195);
        assertThat(QualityChecker.check(pub(Platform.TIKTOK, "Publicación", text, "#ab"), List.of(), none, Map.of()))
                .doesNotContainKey("TEXT_TOO_LONG");
        assertThat(QualityChecker.check(pub(Platform.TIKTOK, "Publicación", text, "#abc"), List.of(), none, Map.of())
                .get("TEXT_TOO_LONG")).contains("2201 caracteres");
        assertThat(QualityChecker.check(pub(Platform.TIKTOK, "Publicación", "a".repeat(2200), null), List.of(), none, Map.of()))
                .doesNotContainKey("TEXT_TOO_LONG");
        assertThat(QualityChecker.check(pub(Platform.TIKTOK, "Publicación", "a".repeat(2201), ""), List.of(), none, Map.of())
                .get("TEXT_TOO_LONG")).contains("2201 caracteres");
    }

    @Test
    void anInstagramPostAllowsThirtyDifferentHashtagsAndIgnoresCase() {
        String thirty = IntStream.rangeClosed(1, 30).mapToObj(i -> "#t" + i).collect(Collectors.joining(" "));
        var none = new QualityRules(List.of(), "", "");
        assertThat(QualityChecker.check(pub(Platform.INSTAGRAM, "Publicación", GOOD_TEXT, thirty), List.of(), none, Map.of()))
                .doesNotContainKey("HASHTAGS_TOO_MANY");
        assertThat(QualityChecker.check(pub(Platform.INSTAGRAM, "Publicación", GOOD_TEXT, thirty + " #t31"), List.of(), none, Map.of())
                .get("HASHTAGS_TOO_MANY")).contains("Lleva 31 hashtags");
        // Con otra mayúscula cuenta como el mismo; y TikTok no tiene este límite
        assertThat(QualityChecker.check(pub(Platform.INSTAGRAM, "Publicación", GOOD_TEXT, thirty + " #T1"), List.of(), none, Map.of()))
                .doesNotContainKey("HASHTAGS_TOO_MANY");
        assertThat(QualityChecker.check(pub(Platform.TIKTOK, "Publicación", GOOD_TEXT, thirty + " #t31"), List.of(), none, Map.of()))
                .doesNotContainKey("HASHTAGS_TOO_MANY");
    }

    @Test
    void aBlankLineInTheCallToActionIsNotAFormulation() {
        var blankLine = new QualityRules(List.of(), "Comenta DELITO\n\nBusca a Lito", "");
        var issues = QualityChecker.check(pub(Platform.INSTAGRAM, "Publicación", "Un poema sin más.", "#poesia"), List.of(), blankLine, Map.of());
        assertThat(issues.get("CTA_MISSING")).contains("Comenta DELITO").contains("Busca a Lito");
    }

    @Test
    void aFileIsTooBigOnlyAboveTheLimitOfItsPlatformAndKind() throws Exception {
        var insta = pub(Platform.INSTAGRAM, "Publicación", GOOD_TEXT, GOOD_TAGS);
        String exact = sized("exacta.jpg", 8 * QualityChecker.MB);
        String over = sized("pesada.jpg", 9 * QualityChecker.MB);
        var issues = QualityChecker.check(insta, List.of(exact, over), IDENTITY, Map.of());
        assertThat(issues).doesNotContainKey("FILE_SIZE:" + exact);
        assertThat(issues.get("FILE_SIZE:" + over)).contains("pesa 9 MB").contains("el máximo es 8 MB");
        // TikTok: fotos de hasta 20 MB; un vídeo de 25 MB no se mide con el límite de la foto
        var tiktok = pub(Platform.TIKTOK, "Publicación", GOOD_TEXT, GOOD_TAGS);
        String photo9 = sized("foto-nueve.jpg", 9 * QualityChecker.MB);
        String photo21 = sized("foto-veintiuna.jpg", 21 * QualityChecker.MB);
        var tiktokPhotos = QualityChecker.check(tiktok, List.of(photo9, photo21), IDENTITY, Map.of());
        assertThat(tiktokPhotos).doesNotContainKey("FILE_SIZE:" + photo9);
        assertThat(tiktokPhotos.get("FILE_SIZE:" + photo21)).contains("máximo es 20 MB");
        String video = sized("video-tiktok.mp4", 25 * QualityChecker.MB);
        assertThat(QualityChecker.check(pub(Platform.TIKTOK, "Vídeo", GOOD_TEXT, GOOD_TAGS), List.of(video), IDENTITY, Map.of()))
                .doesNotContainKey("FILE_SIZE:" + video);
    }

    @Test
    void anInstagramVideoHasTheLimitOfItsKind() throws Exception {
        String story = sized("historia.mp4", 101 * QualityChecker.MB);
        assertThat(QualityChecker.check(pub(Platform.INSTAGRAM, "Historia", null, null), List.of(story), IDENTITY, Map.of())
                .get("FILE_SIZE:" + story)).contains("máximo es 100 MB");
        String reel = sized("reel.mp4", 101 * QualityChecker.MB);
        String longReel = sized("reel-largo.mp4", 301 * QualityChecker.MB);
        var reels = QualityChecker.check(pub(Platform.INSTAGRAM, "Reel", GOOD_TEXT, GOOD_TAGS), List.of(reel, longReel), IDENTITY, Map.of());
        assertThat(reels).doesNotContainKey("FILE_SIZE:" + reel);
        assertThat(reels.get("FILE_SIZE:" + longReel)).contains("máximo es 300 MB");
    }

    @Test
    void aCarouselHasAtMostTwentyItemsOnInstagramAndThirtyFiveOnTikTok() {
        var insta = pub(Platform.INSTAGRAM, "Carrusel", GOOD_TEXT, GOOD_TAGS);
        assertThat(QualityChecker.check(insta, missingFiles(20), IDENTITY, Map.of())).doesNotContainKey("CAROUSEL_COUNT");
        assertThat(QualityChecker.check(insta, missingFiles(21), IDENTITY, Map.of()).get("CAROUSEL_COUNT"))
                .contains("21 elementos").contains("máximo es 20");
        var tiktok = pub(Platform.TIKTOK, "Carrusel", GOOD_TEXT, GOOD_TAGS);
        assertThat(QualityChecker.check(tiktok, missingFiles(35), IDENTITY, Map.of())).doesNotContainKey("CAROUSEL_COUNT");
        assertThat(QualityChecker.check(tiktok, missingFiles(36), IDENTITY, Map.of()).get("CAROUSEL_COUNT")).contains("máximo es 35");
    }

    @Test
    void aReelOrVideoNeedsAVideoFileButItsCoverCanBeAnImage() throws Exception {
        var reel = pub(Platform.INSTAGRAM, "Reel", GOOD_TEXT, GOOD_TAGS);
        assertThat(QualityChecker.check(reel, List.of(image("portada.jpg", 1080, 1920, "jpg")), IDENTITY, Map.of()))
                .containsKey("VIDEO_MISSING");
        assertThat(QualityChecker.check(pub(Platform.INSTAGRAM, "Vídeo", GOOD_TEXT, GOOD_TAGS),
                List.of(image("portada-vídeo.jpg", 1080, 1920, "jpg")), IDENTITY, Map.of()).get("VIDEO_MISSING"))
                .contains("Un vídeo necesita un archivo de vídeo");
        String cover = image("portada.png", 1080, 1920, "png");
        String clip = sized("clip.mp4", QualityChecker.MB);
        assertThat(QualityChecker.check(reel, List.of(cover, clip), IDENTITY, Map.of()))
                .doesNotContainKeys("FILE_FORMAT:" + cover, "VIDEO_MISSING");
        assertThat(QualityChecker.check(pub(Platform.INSTAGRAM, "Publicación", GOOD_TEXT, GOOD_TAGS),
                List.of(image("p.jpg", 1080, 1080, "jpg")), IDENTITY, Map.of())).doesNotContainKey("VIDEO_MISSING");
    }

    @Test
    void theFormatOfEachFileIsCheckedForItsPlatform() throws Exception {
        var post = pub(Platform.INSTAGRAM, "Publicación", GOOD_TEXT, GOOD_TAGS);
        String pdf = Files.writeString(dir.resolve("texto.pdf"), "x").toString();
        String png = image("foto.png", 1080, 1080, "png");
        String jpeg = image("foto.jpeg", 1080, 1080, "jpg");
        String webm = Files.writeString(dir.resolve("video.webm"), "x").toString();
        var issues = QualityChecker.check(post, List.of(pdf, png, jpeg, webm), IDENTITY, Map.of());
        assertThat(issues.get("FILE_FORMAT:" + pdf)).contains("Formato no admitido (pdf)");
        assertThat(issues.get("FILE_FORMAT:" + png)).contains("Instagram solo admite imágenes JPEG");
        assertThat(issues).doesNotContainKey("FILE_FORMAT:" + jpeg);
        assertThat(issues.get("FILE_FORMAT:" + webm)).contains("Instagram solo admite vídeos MP4 o MOV");
        String m4v = Files.writeString(dir.resolve("clip.m4v"), "x").toString();
        assertThat(QualityChecker.check(pub(Platform.TIKTOK, "Publicación", GOOD_TEXT, GOOD_TAGS), List.of(m4v), IDENTITY, Map.of())
                .get("FILE_FORMAT:" + m4v)).contains("TikTok solo admite vídeos MP4, MOV o WebM");
    }

    @Test
    void aHiddenFileNamedLikeAJpegIsStillAJpeg() throws Exception {
        String hidden = image(".jpg", 1080, 1080, "jpg");
        assertThat(QualityChecker.check(pub(Platform.INSTAGRAM, "Publicación", GOOD_TEXT, GOOD_TAGS), List.of(hidden), IDENTITY, Map.of()))
                .doesNotContainKey("FILE_FORMAT:" + hidden);
    }

    @Test
    void anInstagramPostKeepsItsRatioBetweenFourFifthsAndOneNinetyOneToOne() throws Exception {
        var post = pub(Platform.INSTAGRAM, "Publicación", GOOD_TEXT, GOOD_TAGS);
        String limitLow = image("cuatro-quintos.jpg", 79, 100, "jpg");
        String limitHigh = image("panoramica.jpg", 192, 100, "jpg");
        String tooTall = image("alta.jpg", 78, 100, "jpg");
        var issues = QualityChecker.check(post, List.of(limitLow, limitHigh, tooTall), IDENTITY, Map.of());
        assertThat(issues).doesNotContainKeys("IMAGE_RATIO:" + limitLow, "IMAGE_RATIO:" + limitHigh);
        assertThat(issues.get("IMAGE_RATIO:" + tooTall)).contains("78×100").contains("de 4:5 a 1,91:1");
    }

    @Test
    void storiesMustBeVerticalButAnInstagramReelCoverIsNotChecked() throws Exception {
        String square = image("cuadrada.jpg", 1080, 1080, "jpg");
        assertThat(QualityChecker.check(pub(Platform.INSTAGRAM, "Historia", null, null), List.of(square), IDENTITY, Map.of())
                .get("IMAGE_RATIO:" + square)).contains("lo recomendado es vertical 9:16");
        String cover = image("portada-cuadrada.jpg", 1080, 1080, "jpg");
        String clip = sized("clip-reel.mp4", QualityChecker.MB);
        assertThat(QualityChecker.check(pub(Platform.INSTAGRAM, "Reel", GOOD_TEXT, GOOD_TAGS), List.of(cover, clip), IDENTITY, Map.of()))
                .doesNotContainKey("IMAGE_RATIO:" + cover);
    }

    @Test
    void anImageWhoseSizeCannotBeReadSaysSo() throws Exception {
        String broken = Files.writeString(dir.resolve("roto.jpg"), "no es una imagen").toString();
        assertThat(QualityChecker.check(pub(Platform.INSTAGRAM, "Publicación", GOOD_TEXT, GOOD_TAGS), List.of(broken), IDENTITY, Map.of())
                .get("IMAGE_RATIO:" + broken)).contains("No se pueden leer las dimensiones");
    }
}
