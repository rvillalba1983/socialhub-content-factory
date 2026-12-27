package com.socialhub.platform.desktop;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Las banderas del arranque de escritorio (sin arrancar nada: prepare() toca la carpeta de datos real y el puerto 8686). */
class DesktopUnitTest {

    private String desktop;
    private String background;

    @BeforeEach
    void save() {
        desktop = System.getProperty("socialhub.desktop");
        background = System.getProperty("socialhub.background");
        System.clearProperty("socialhub.desktop");
        System.clearProperty("socialhub.background");
    }

    @AfterEach
    void restore() {
        restore("socialhub.desktop", desktop);
        restore("socialhub.background", background);
    }

    private static void restore(String key, String value) {
        if (value == null) System.clearProperty(key); else System.setProperty(key, value);
    }

    @Test
    void constantsPointToLocalhost() {
        assertThat(Desktop.PORT).isEqualTo(8686);
        assertThat(Desktop.URL).isEqualTo("http://localhost:8686/");
    }

    @Test
    void desktopModeIsOnlyOnWhenThePropertyIsTrue() {
        assertThat(Desktop.enabled()).isFalse();
        System.setProperty("socialhub.desktop", "true");
        assertThat(Desktop.enabled()).isTrue();
        System.setProperty("socialhub.desktop", "false");
        assertThat(Desktop.enabled()).isFalse();
    }

    @Test
    void theBackgroundFlagComesFromTheArguments() {
        assertThat(Desktop.background()).isFalse();
        Desktop.readArguments(new String[] {"--otra", "--Background"});
        assertThat(Desktop.background()).isFalse();
        Desktop.readArguments(new String[] {});
        assertThat(Desktop.background()).isFalse();
        Desktop.readArguments(new String[] {"--otra", "--background"});
        assertThat(Desktop.background()).isTrue();
        assertThat(System.getProperty("socialhub.background")).isEqualTo("true");
    }
}
