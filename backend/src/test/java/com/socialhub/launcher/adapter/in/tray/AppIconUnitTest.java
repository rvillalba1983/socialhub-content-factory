package com.socialhub.launcher.adapter.in.tray;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

/** El icono de la bandeja: cuadrado redondeado oscuro con una «S» clara, al tamaño pedido. */
class AppIconUnitTest {

    private static int count(BufferedImage image, java.util.function.IntPredicate test) {
        int n = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) if (test.test(image.getRGB(x, y))) n++;
        }
        return n;
    }

    @Test
    void hasTheRequestedSizeAndTransparentRoundedCorners() {
        for (int size : new int[] {16, 32, 256}) {
            BufferedImage icon = AppIcon.draw(size);
            assertThat(icon.getWidth()).isEqualTo(size);
            assertThat(icon.getHeight()).isEqualTo(size);
            assertThat(icon.getType()).isEqualTo(BufferedImage.TYPE_INT_ARGB);
            assertThat(icon.getRGB(0, 0) >>> 24).as("esquina %d", size).isLessThan(128);
            assertThat(icon.getRGB(size / 2, 1) >>> 24).as("borde superior %d", size).isEqualTo(255);
        }
    }

    @Test
    void isDarkWithALightLetterInTheMiddle() {
        BufferedImage icon = AppIcon.draw(128);
        assertThat(icon.getRGB(64, 2)).isEqualTo(0xFF0D1117);
        int light = count(icon, argb -> (argb >>> 24) == 255 && ((argb >> 16) & 0xFF) > 0xD0 && ((argb >> 8) & 0xFF) > 0xD0);
        assertThat(light).as("píxeles de la S").isBetween(200, 4000);
        int minX = 128, maxX = 0, minY = 128, maxY = 0;
        for (int y = 0; y < 128; y++) {
            for (int x = 0; x < 128; x++) {
                int argb = icon.getRGB(x, y);
                if ((argb >>> 24) == 255 && ((argb >> 16) & 0xFF) > 0xD0 && ((argb >> 8) & 0xFF) > 0xD0) {
                    minX = Math.min(minX, x); maxX = Math.max(maxX, x); minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                }
            }
        }
        assertThat((minX + maxX) / 2.0).as("centro horizontal de la letra").isCloseTo(64, org.assertj.core.api.Assertions.within(13.0));
        assertThat((minY + maxY) / 2.0).as("centro vertical de la letra").isCloseTo(64, org.assertj.core.api.Assertions.within(13.0));
    }
    @Test
    void theCornerRadiusGrowsWithTheSize() {
        BufferedImage small = AppIcon.draw(16);
        BufferedImage big = AppIcon.draw(256);
        assertThat(small.getRGB(0, 0) >>> 24).isLessThan(128);
        assertThat(big.getRGB(3, 3) >>> 24).isZero();
        assertThat(big.getRGB(10, 10) >>> 24).isEqualTo(255);
        assertThat(big.getRGB(40, 40) >>> 24).isEqualTo(255);
    }

    @Test
    void theLetterEdgesAreAntialiased() {
        BufferedImage icon = AppIcon.draw(128);
        int soft = 0;
        for (int y = 32; y < 96; y++) {
            for (int x = 32; x < 96; x++) {
                int rgb = icon.getRGB(x, y);
                int red = (rgb >> 16) & 0xFF;
                if (red > 0x20 && red < 0xD0) soft++;
            }
        }
        assertThat(soft).as("píxeles de color intermedio en los bordes de la letra").isGreaterThan(20);
    }

    @Test
    void theRoundedCornersAreAntialiased() {
        BufferedImage icon = AppIcon.draw(32);
        assertThat(count(icon, argb -> (argb >>> 24) > 0 && (argb >>> 24) < 255)).as("píxeles semitransparentes").isGreaterThan(10);
    }
}
