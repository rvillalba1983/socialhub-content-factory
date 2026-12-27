package com.socialhub.launcher.adapter.out.tray;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Sin SocialHub instalado (sin socialhub.desktop) no hay icono y no se avisa, sin error. */
class TrayBalloonUnitTest {

    private final TrayBalloon balloon = new TrayBalloon();

    @Test
    void withoutTheInstalledAppThereIsNoIcon() {
        assertThat(balloon.available()).isFalse();
    }
}
