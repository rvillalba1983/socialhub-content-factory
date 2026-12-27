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
        int centerLight = 0;
        for (int y = 32; y < 96; y++) {
            for (int x = 32; x < 96; x++) if (((icon.getRGB(x, y) >> 16) & 0xFF) > 0xD0) centerLight++;
        }
        assertThat(centerLight).as("la letra está centrada").isBetween(light - 30, light);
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
}
