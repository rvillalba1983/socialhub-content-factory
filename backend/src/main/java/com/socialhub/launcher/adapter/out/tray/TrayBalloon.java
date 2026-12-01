package com.socialhub.launcher.adapter.out.tray;

import com.socialhub.launcher.domain.TrayMenu;
import com.socialhub.platform.desktop.Desktop;
import com.socialhub.platform.desktop.DesktopNotifier;
import java.awt.GraphicsEnvironment;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.util.Arrays;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Globo de Windows con el icono que ya pone el lanzador. No guarda el icono: lo busca en la bandeja por su texto, así este
 * adaptador no depende del que lo instala. Sin SocialHub instalado, sin pantalla o sin bandeja, no hay icono y no se
 * avisa (sin error).
 */
@Slf4j
@Component
class TrayBalloon implements DesktopNotifier {

    @Override
    public boolean available() { return icon().isPresent(); }

    @Override
    public void show(String title, String message) {
        try {
            icon().ifPresent(icon -> icon.displayMessage(title, message, TrayIcon.MessageType.WARNING));
        } catch (Throwable e) {
            // Un globo que no sale no es un error de SocialHub
            log.debug("No se pudo mostrar el globo de Windows: {}", e.toString());
        }
    }

    private static Optional<TrayIcon> icon() {
        try {
            if (!Desktop.enabled() || GraphicsEnvironment.isHeadless() || !SystemTray.isSupported()) return Optional.empty();
            return Arrays.stream(SystemTray.getSystemTray().getTrayIcons())
                    .filter(i -> TrayMenu.TOOLTIP.equals(i.getToolTip())).findFirst();
        } catch (Throwable e) {
            // Sin pantalla o con un fallo gráfico: simplemente no hay icono
            return Optional.empty();
        }
    }
}
