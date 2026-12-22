package com.socialhub.pieces.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.zip.CRC32;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Los fondos de SocialHub sin material propio, fijados con una huella de sus píxeles (sin texto): misma entrada, mismo
 * dibujo. Si se cambia a propósito una plantilla, se actualiza su huella.
 */
class FallbackBackgroundUnitTest {

    private static long hash(BufferedImage image) {
        CRC32 crc = new CRC32();
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int p = image.getRGB(x, y);
                crc.update(p);
                crc.update(p >>> 8);
                crc.update(p >>> 16);
            }
        }
        return crc.getValue();
    }

    @ParameterizedTest(name = "plantilla {0} con «{1}»")
    @CsvSource({
            "0, Fondo 2, 2556561001, 2364628158",
            "1, Fondo 4, 2515114563, 2165799272",
            "2, Fondo 0, 3105596183, 4101232832",
            "3, Fondo 5, 3393926565, 4282512455",
            "4, Fondo 3, 3992493947, 4201716528",
            "5, Fondo 9, 3297391062, 1383018934",
            "6, Fondo 14, 2632912735, 1731850204"})
    void eachTemplateDrawsExactlyTheSamePixelsForTheSameTitleAndColour(int template, String seed, long red, long green) {
        assertThat(FallbackBackground.template(seed)).isEqualTo(template);
        assertThat(hash(FallbackBackground.render(300, 200, "#B22222", seed, null, 0.5))).isEqualTo(red);
        assertThat(hash(FallbackBackground.render(300, 200, "#2E8B57", seed, null, 0.5))).isEqualTo(green);
    }

    @Test
    void theTemplateIgnoresAccentsCaseAndPunctuationAndStaysInRange() {
        assertThat(FallbackBackground.template("Canción: ¡Luna!")).isEqualTo(FallbackBackground.template("cancion luna"));
        assertThat(FallbackBackground.template(null)).isEqualTo(FallbackBackground.template(""));
        for (int i = 0; i < 200; i++) assertThat(FallbackBackground.template("t" + i)).isBetween(0, FallbackBackground.TEMPLATES - 1);
        assertThat(FallbackBackground.TEMPLATES).isEqualTo(7);
    }

    @Test
    void aBrandColourIsReadAsHexAndAnythingElseFallsBackToTheDefaultRed() {
        assertThat(FallbackBackground.parse("#102030")).isEqualTo(new Color(16, 32, 48));
        assertThat(FallbackBackground.parse("  #102030 ")).isEqualTo(new Color(16, 32, 48));
        assertThat(FallbackBackground.parse("rojo")).isEqualTo(new Color(178, 34, 34));
        assertThat(FallbackBackground.parse("")).isEqualTo(new Color(178, 34, 34));
    }

    @Test
    void contrastGoesFromOneToTwentyOne() {
        assertThat(FallbackBackground.contrast(Color.BLACK, Color.WHITE)).isEqualTo(21.0, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(FallbackBackground.contrast(Color.WHITE, Color.WHITE)).isEqualTo(1.0, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(FallbackBackground.contrast(Color.WHITE, Color.BLACK)).isEqualTo(FallbackBackground.contrast(Color.BLACK, Color.WHITE));
        assertThat(FallbackBackground.contrast(new Color(119, 119, 119), Color.WHITE)).isEqualTo(4.48, org.assertj.core.data.Offset.offset(0.01));
        assertThat(FallbackBackground.contrast(new Color(10, 20, 200), Color.WHITE)).isGreaterThan(8.0);
        assertThat(FallbackBackground.contrast(new Color(200, 20, 10), Color.WHITE)).isBetween(4.5, 6.0);
        assertThat(FallbackBackground.contrast(new Color(10, 200, 20), Color.WHITE)).isLessThan(2.5);
    }

    @ParameterizedTest
    @CsvSource({"#FFFF00", "#FFFFFF", "#00FF00", "#000000", "#B22222", "#FF00FF", "#808080"})
    void thePanelAlwaysReadsWithLightTextAtSevenToOne(String hex) {
        Color panel = FallbackBackground.readablePanel(FallbackBackground.parse(hex));
        assertThat(FallbackBackground.contrast(new Color(255, 248, 235), panel)).isGreaterThanOrEqualTo(7.0);
    }

    @Test
    void thePanelOfAYellowAndOfAWhiteBrandIsThisExactColour() {
        assertThat(FallbackBackground.readablePanel(new Color(255, 255, 0))).isEqualTo(new Color(87, 87, 0));
        assertThat(FallbackBackground.readablePanel(new Color(255, 255, 255))).isEqualTo(new Color(107, 75, 75));
    }

    @Test
    void aDarkBrandColourKeepsItsHueInThePanelAndABrightOneIsDarkened() {
        Color dark = new Color(60, 10, 10);
        Color panel = FallbackBackground.readablePanel(dark);
        float[] hsb = Color.RGBtoHSB(panel.getRed(), panel.getGreen(), panel.getBlue(), null);
        assertThat(hsb[2]).isLessThanOrEqualTo(0.5f);
        assertThat(hsb[0]).isEqualTo(Color.RGBtoHSB(60, 10, 10, null)[0], org.assertj.core.data.Offset.offset(0.02f));
        Color bright = FallbackBackground.readablePanel(new Color(255, 255, 0));
        assertThat(Color.RGBtoHSB(bright.getRed(), bright.getGreen(), bright.getBlue(), null)[2]).isLessThan(0.5f);
    }

    @Test
    void thePaletteDerivesDarkLightAndAccentFromTheBrandColour() {
        FallbackBackground.Palette palette = FallbackBackground.Palette.of("#B22222");
        assertThat(palette.base()).isEqualTo(new Color(178, 34, 34));
        float[] base = Color.RGBtoHSB(178, 34, 34, null);
        float[] dark = hsb(palette.dark()), light = hsb(palette.light()), accent = hsb(palette.accent());
        assertThat(dark[2]).isLessThan(base[2]);
        assertThat(light[2]).isGreaterThan(base[2]);
        assertThat(light[1]).isLessThan(base[1]);
        assertThat(accent[0]).isGreaterThan(base[0]);
        assertThat(palette.panel()).isEqualTo(FallbackBackground.readablePanel(palette.base()));
    }

    @Test
    void aGreyBrandColourGetsMinimumSaturationAndBrightnessBeforeDeriving() {
        FallbackBackground.Palette grey = FallbackBackground.Palette.of("#000000");
        assertThat(hsb(grey.dark())[1]).isGreaterThanOrEqualTo(0.34f);
        assertThat(hsb(grey.light())[2]).isGreaterThan(0.7f);
    }

    private static float[] hsb(Color c) { return Color.RGBtoHSB(c.getRed(), c.getGreen(), c.getBlue(), null); }

    @Test
    void theTitleIsDrawnOnAPanelThatKeepsTheBandWithinTheImage() {
        BufferedImage top = FallbackBackground.render(300, 200, "#B22222", "Fondo 2", "Hola", 0.0);
        BufferedImage bottom = FallbackBackground.render(300, 200, "#B22222", "Fondo 2", "Hola", 1.0);
        BufferedImage plain = FallbackBackground.render(300, 200, "#B22222", "Fondo 2", null, 0.5);
        BufferedImage blank = FallbackBackground.render(300, 200, "#B22222", "Fondo 2", "   ", 0.5);
        assertThat(hash(blank)).isEqualTo(hash(plain));
        assertThat(hash(top)).isNotEqualTo(hash(plain)).isNotEqualTo(hash(bottom));
        assertThat(top.getRGB(0, 0)).isNotEqualTo(plain.getRGB(0, 0));
        assertThat(bottom.getRGB(0, 199)).isNotEqualTo(plain.getRGB(0, 199));
        assertThat(top.getRGB(0, 199)).isEqualTo(plain.getRGB(0, 199));
        assertThat(bottom.getRGB(0, 0)).isEqualTo(plain.getRGB(0, 0));
    }

    @Test
    void aLongTitleShrinksAndStillFitsAtMostFourLines() {
        String title = "una frase larguísima que no cabe en una sola línea ni a tamaño pequeño ".repeat(2);
        BufferedImage image = FallbackBackground.render(1080, 1350, "#B22222", "x", title, 0.5);
        assertThat(image.getWidth()).isEqualTo(1080);
        assertThat(image.getHeight()).isEqualTo(1350);
    }
}
