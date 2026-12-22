package com.socialhub.pieces.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Las primitivas de dibujo de las piezas, comprobadas sobre píxeles. */
class DrawingUnitTest {

    @TempDir Path dir;

    private static BufferedImage solid(int w, int h, int type, int argb) {
        BufferedImage image = new BufferedImage(w, h, type);
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) image.setRGB(x, y, argb);
        return image;
    }

    private static int rgb(BufferedImage image, int x, int y) { return image.getRGB(x, y) & 0xFFFFFF; }

    @Test
    void theFontsAreTheBundledOnesAtTheRequestedSize() {
        assertThat(Drawing.bold(40).getSize2D()).isEqualTo(40f);
        assertThat(Drawing.italic(22).getSize2D()).isEqualTo(22f);
        assertThat(Drawing.bold(40).getFamily()).containsIgnoringCase("DejaVu");
        assertThat(Drawing.italic(22).isItalic() || Drawing.italic(22).getFontName().toLowerCase().contains("italic")).isTrue();
        assertThat(Drawing.bold(40).getFontName().toLowerCase()).contains("bold");
    }

    @Test
    void thePaletteIsTheOneOfPromoPy() {
        assertThat(Drawing.CREAM).isEqualTo(new Color(250, 244, 232));
        assertThat(Drawing.INK).isEqualTo(new Color(40, 30, 22));
        assertThat(Drawing.RED).isEqualTo(new Color(178, 34, 34));
        assertThat(Drawing.LIGHT).isEqualTo(new Color(255, 248, 235));
        assertThat(Drawing.WARM).isEqualTo(new Color(240, 210, 170));
        assertThat(Drawing.ACCENT).isEqualTo(new Color(230, 120, 100));
        assertThat(Drawing.SHADE).isEqualTo(new Color(20, 14, 8));
    }

    @Test
    void aCanvasIsFilledWithItsBackground() {
        BufferedImage canvas = Drawing.canvas(6, 4, Drawing.RED);
        assertThat(canvas.getType()).isEqualTo(BufferedImage.TYPE_INT_RGB);
        assertThat(canvas.getWidth()).isEqualTo(6);
        assertThat(canvas.getHeight()).isEqualTo(4);
        assertThat(rgb(canvas, 0, 0)).isEqualTo(Drawing.RED.getRGB() & 0xFFFFFF);
        assertThat(rgb(canvas, 5, 3)).isEqualTo(Drawing.RED.getRGB() & 0xFFFFFF);
    }

    @Test
    void anRgbImageIsKeptAndATransparentOneIsFlattenedOnWhite() {
        BufferedImage rgb = solid(2, 2, BufferedImage.TYPE_INT_RGB, 0x123456);
        assertThat(Drawing.rgb(rgb)).isSameAs(rgb);
        BufferedImage clear = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
        BufferedImage flat = Drawing.rgb(clear);
        assertThat(flat.getType()).isEqualTo(BufferedImage.TYPE_INT_RGB);
        assertThat(rgb(flat, 1, 1)).isEqualTo(0xFFFFFF);
    }

    @Test
    void readsAnImageAndRejectsAFileThatIsNot() throws IOException {
        Path png = dir.resolve("a.png");
        ImageIO.write(solid(3, 2, BufferedImage.TYPE_INT_RGB, 0x00FF00), "png", png.toFile());
        BufferedImage read = Drawing.read(png);
        assertThat(read.getWidth()).isEqualTo(3);
        assertThat(rgb(read, 0, 0)).isEqualTo(0x00FF00);
        Path text = Files.writeString(dir.resolve("b.png"), "no soy una imagen");
        assertThatThrownBy(() -> Drawing.read(text)).isInstanceOf(IOException.class).hasMessage("No es una imagen válida: b.png");
    }

    @Test
    void coverFillsTheSizeAndCropsAtTheGivenPoint() {
        BufferedImage wide = new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 40; x++) for (int y = 0; y < 20; y++) wide.setRGB(x, y, x < 20 ? 0xFF0000 : 0x0000FF);
        BufferedImage left = Drawing.cover(wide, 20, 20, 0, 0);
        BufferedImage right = Drawing.cover(wide, 20, 20, 1, 1);
        BufferedImage middle = Drawing.cover(wide, 20, 20, 0.5, 0.5);
        assertThat(left.getWidth()).isEqualTo(20);
        assertThat(left.getHeight()).isEqualTo(20);
        assertThat(rgb(left, 2, 10)).isEqualTo(0xFF0000);
        assertThat(rgb(right, 17, 10)).isEqualTo(0x0000FF);
        assertThat(rgb(middle, 1, 10)).isEqualTo(0xFF0000);
        assertThat(rgb(middle, 18, 10)).isEqualTo(0x0000FF);
    }

    @Test
    void scalingDownALotGoesInHalvesAndEndsExactlyAtTheSize() {
        BufferedImage big = solid(64, 32, BufferedImage.TYPE_INT_RGB, 0x808080);
        BufferedImage small = Drawing.scale(big, 5, 3);
        assertThat(small.getWidth()).isEqualTo(5);
        assertThat(small.getHeight()).isEqualTo(3);
        assertThat(rgb(small, 2, 1)).isEqualTo(0x808080);
        BufferedImage up = Drawing.scale(solid(2, 2, BufferedImage.TYPE_INT_RGB, 0x808080), 7, 5);
        assertThat(up.getWidth()).isEqualTo(7);
        assertThat(up.getHeight()).isEqualTo(5);
    }

    @Test
    void scalingDownStripesByHalvesKeepsTheirAverageInsteadOfLosingThem() {
        BufferedImage stripes = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 64; x++) for (int y = 0; y < 64; y++) stripes.setRGB(x, y, (x / 4) % 2 == 0 ? 0xFFFFFF : 0x000000);
        BufferedImage small = Drawing.scale(stripes, 8, 8);
        int grey = 0;
        for (int x = 0; x < 8; x++) grey += (small.getRGB(x, 4) >> 8) & 0xFF;
        assertThat(grey / 8).isBetween(40, 215);
    }

    @Test
    void aCopyHasTheSamePixelsButIsAnotherImage() {
        BufferedImage original = solid(3, 3, BufferedImage.TYPE_INT_RGB, 0x00FF00);
        BufferedImage copy = Drawing.copy(original);
        assertThat(copy).isNotSameAs(original);
        assertThat(rgb(copy, 1, 1)).isEqualTo(0x00FF00);
        assertThat(copy.getWidth()).isEqualTo(3);
        assertThat(copy.getHeight()).isEqualTo(3);
    }

    @Test
    void graphicsAreAntialiasedWithQualityInterpolation() {
        Graphics2D g = Drawing.graphics(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB));
        assertThat(g.getRenderingHint(RenderingHints.KEY_ANTIALIASING)).isEqualTo(RenderingHints.VALUE_ANTIALIAS_ON);
        assertThat(g.getRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING)).isEqualTo(RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        assertThat(g.getRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS)).isEqualTo(RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        assertThat(g.getRenderingHint(RenderingHints.KEY_RENDERING)).isEqualTo(RenderingHints.VALUE_RENDER_QUALITY);
        assertThat(g.getRenderingHint(RenderingHints.KEY_INTERPOLATION)).isEqualTo(RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.dispose();
    }

    @Test
    void wrapBreaksOnWordsWithinTheWidth() {
        BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = Drawing.graphics(image);
        Font font = Drawing.bold(30);
        int one = g.getFontMetrics(font).stringWidth("hola");
        int two = g.getFontMetrics(font).stringWidth("hola mundo");
        assertThat(Drawing.wrap(g, "  hola   mundo  ", font, two)).containsExactly("hola mundo");
        assertThat(Drawing.wrap(g, "hola mundo", font, two - 1)).containsExactly("hola", "mundo");
        assertThat(Drawing.wrap(g, "hola hola hola", font, one)).containsExactly("hola", "hola", "hola");
        assertThat(Drawing.wrap(g, "supercalifragilistico", font, 5)).containsExactly("supercalifragilistico");
        assertThat(Drawing.wrap(g, "   ", font, 100)).isEmpty();
        assertThat(Drawing.wrap(g, "a\nb\tc", font, 1000)).containsExactly("a b c");
        g.dispose();
    }

    @Test
    void centeredTextIsPaintedAroundTheMiddleBelowTheTopLine() {
        BufferedImage image = Drawing.canvas(400, 100, Color.WHITE);
        Graphics2D g = Drawing.graphics(image);
        Drawing.centered(g, 20, "MMMM", Drawing.bold(30), Color.BLACK, 400);
        g.dispose();
        int minX = 400, maxX = 0, minY = 100, maxY = 0;
        for (int x = 0; x < 400; x++) for (int y = 0; y < 100; y++) {
            if (rgb(image, x, y) != 0xFFFFFF) { minX = Math.min(minX, x); maxX = Math.max(maxX, x); minY = Math.min(minY, y); maxY = Math.max(maxY, y); }
        }
        assertThat((minX + maxX) / 2.0).isBetween(195.0, 205.0);
        assertThat(minY).isGreaterThanOrEqualTo(20);
        assertThat(maxY).isLessThan(20 + 45);
        assertThat(maxY - minY).isGreaterThan(18); // la tipografía pedida (30 px), no la de por defecto
    }

    @Test
    void aBlockReturnsTheNextYAfterEachLineWithItsGap() {
        BufferedImage image = Drawing.canvas(600, 400, Color.WHITE);
        Graphics2D g = Drawing.graphics(image);
        Font font = Drawing.bold(20);
        // con margen 0, tres palabras largas no caben juntas en 150 px → una por línea
        int next = Drawing.block(g, 10, "Granada Granada Granada", font, Color.BLACK, 150, 0, 7);
        assertThat(next).isEqualTo(10 + 3 * (20 + 7));
        assertThat(Drawing.block(g, 10, "hola", font, Color.BLACK, 600)).isEqualTo(10 + 20 + 18);
        // el margen por defecto de 80 px estrecha el ancho a 440
        int narrow = Drawing.block(g, 0, "x ".repeat(100).trim(), font, Color.BLACK, 600);
        int wide = Drawing.block(g, 0, "x ".repeat(100).trim(), font, Color.BLACK, 600, 0, 18);
        assertThat(narrow).isGreaterThan(wide);
        g.dispose();
        BufferedImage painted = Drawing.canvas(300, 80, Color.WHITE);
        Graphics2D p = Drawing.graphics(painted);
        Drawing.block(p, 10, "Hola", font, Color.BLACK, 300);
        p.dispose();
        boolean ink = false;
        for (int x = 0; x < 300; x++) for (int y = 0; y < 80; y++) ink |= rgb(painted, x, y) != 0xFFFFFF;
        assertThat(ink).isTrue();
    }

    @Test
    void shadeBlendsTheShadeColourOverTheAreaOnlyAndRestoresTheComposite() {
        BufferedImage image = Drawing.canvas(10, 10, Color.WHITE);
        Graphics2D g = Drawing.graphics(image);
        Drawing.shade(g, 2, 2, 4, 4, 255);
        g.dispose();
        assertThat(rgb(image, 3, 3)).isEqualTo(Drawing.SHADE.getRGB() & 0xFFFFFF);
        assertThat(rgb(image, 1, 1)).isEqualTo(0xFFFFFF);
        assertThat(rgb(image, 6, 6)).isEqualTo(0xFFFFFF);
        BufferedImage half = Drawing.canvas(4, 4, Color.WHITE);
        Graphics2D h = Drawing.graphics(half);
        var before = h.getComposite();
        Drawing.shade(h, 0, 0, 4, 4, 128);
        assertThat(h.getComposite()).isSameAs(before);
        h.dispose();
        int red = (half.getRGB(0, 0) >> 16) & 0xFF;
        assertThat(red).isBetween(130, 145);
    }

    @Test
    void withAlphaClampsBetweenZeroAndOne() {
        assertThat(Drawing.withAlpha(Drawing.RED, 0.5).getAlpha()).isEqualTo(128);
        assertThat(Drawing.withAlpha(Drawing.RED, 2).getAlpha()).isEqualTo(255);
        assertThat(Drawing.withAlpha(Drawing.RED, -1).getAlpha()).isZero();
        assertThat(Drawing.withAlpha(Drawing.RED, 1).getAlpha()).isEqualTo(255);
        assertThat(Drawing.withAlpha(Drawing.RED, 0).getAlpha()).isZero();
        assertThat(Drawing.withAlpha(Drawing.RED, 0.5).getRed()).isEqualTo(178);
    }

    @Test
    void aJpgIsWrittenInANewFolderWithTheRequestedQuality() throws IOException {
        BufferedImage noisy = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        java.util.Random random = new java.util.Random(7);
        for (int x = 0; x < 64; x++) for (int y = 0; y < 64; y++) noisy.setRGB(x, y, random.nextInt(0xFFFFFF));
        Path high = dir.resolve("nueva/alta.jpg");
        Path low = dir.resolve("nueva/baja.jpg");
        Drawing.writeJpg(noisy, high, 95);
        Drawing.writeJpg(noisy, low, 10);
        assertThat(Files.size(high)).isGreaterThan(Files.size(low));
        BufferedImage read = ImageIO.read(high.toFile());
        assertThat(read.getWidth()).isEqualTo(64);
        Path withAlpha = dir.resolve("alfa.jpg");
        Drawing.writeJpg(new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB), withAlpha, 90);
        assertThat(ImageIO.read(withAlpha.toFile())).isNotNull();
    }

    @Test
    void aPngKeepsTheExactPixels() throws IOException {
        Path png = dir.resolve("x.png");
        Drawing.writePng(solid(4, 4, BufferedImage.TYPE_INT_RGB, 0x336699), png);
        assertThat(rgb(ImageIO.read(png.toFile()), 2, 2)).isEqualTo(0x336699);
    }
}
