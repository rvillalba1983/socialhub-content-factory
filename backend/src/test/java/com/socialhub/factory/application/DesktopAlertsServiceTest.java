package com.socialhub.factory.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.factory.FactoryAttention;
import com.socialhub.factory.domain.Attention;
import com.socialhub.factory.domain.DesktopNotice;
import com.socialhub.factory.domain.FactoryAlert;
import com.socialhub.factory.domain.NotifiedAlerts;
import com.socialhub.platform.AppMode;
import com.socialhub.platform.AppModeHolder;
import com.socialhub.platform.desktop.DesktopNotifier;
import com.socialhub.production.ProductionQueries;
import com.socialhub.production.domain.ProductionOverview;
import com.socialhub.settings.NoticeSettings;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Cada alerta avisa una sola vez (también tras reiniciar), las que desaparecen se olvidan y el interruptor manda. */
class DesktopAlertsServiceTest {

    /** El almacén en memoria: sobrevive a «reiniciar» porque lo comparten los dos servicios de la prueba. */
    static class MemoryStore implements NotifiedAlerts {
        final Set<String> saved = new HashSet<>();
        @Override public Set<String> keys() { return new HashSet<>(saved); }
        @Override public void add(Collection<String> keys) { saved.addAll(keys); }
        @Override public void retainOnly(Collection<String> current) { saved.retainAll(current); }
    }

    final List<DesktopNotice> shown = new ArrayList<>();
    final MemoryStore store = new MemoryStore();
    final FactoryAttention attention = mock(FactoryAttention.class);
    final ProductionQueries production = mock(ProductionQueries.class);
    final NoticeSettings settings = mock(NoticeSettings.class);
    final AppModeHolder mode = mock(AppModeHolder.class);
    boolean tray = true;
    boolean failShow = false;
    List<FactoryAlert> current = new ArrayList<>();

    final DesktopNotifier notifier = new DesktopNotifier() {
        @Override public boolean available() { return tray; }
        @Override public void show(String title, String message) {
            if (failShow) throw new IllegalStateException("el sistema lo rechaza");
            shown.add(new DesktopNotice(title, message));
        }
    };

    DesktopAlertsServiceTest() {
        when(mode.selected()).thenReturn(AppMode.REAL);
        when(settings.desktopAlertsEnabled()).thenReturn(true);
        when(production.overview()).thenReturn(new ProductionOverview(List.of(), List.of()));
        when(production.alertsOf(any())).thenReturn(List.of());
        when(attention.attention(any())).thenAnswer(i -> new Attention(List.copyOf(current), List.of()));
    }

    DesktopAlertsService service() {
        return new DesktopAlertsService(attention, production, notifier, store, settings, mode);
    }

    static FactoryAlert alert(String id, String title) {
        return new FactoryAlert(FactoryAlert.Kind.FAILED, FactoryAlert.TargetType.PUBLICATION, id, "pub", title, "Detalle");
    }

    @Test
    void anAlertNoticesOnceEvenIfItStaysPending() {
        current.add(alert("p1", "Reel"));
        var service = service();

        service.notifyNew();
        service.notifyNew();
        service.notifyNew();

        assertThat(shown).hasSize(1);
        assertThat(shown.get(0).message()).isEqualTo("Reel. Detalle");
    }

    @Test
    void aNewAlertNoticesAndTheOldOneDoesNotRepeat() {
        current.add(alert("p1", "Reel"));
        var service = service();
        service.notifyNew();

        current.add(alert("p2", "Carrusel"));
        service.notifyNew();

        assertThat(shown).extracting(DesktopNotice::message).containsExactly("Reel. Detalle", "Carrusel. Detalle");
    }

    @Test
    void afterARestartTheSameAlertDoesNotNoticeAgain() {
        current.add(alert("p1", "Reel"));
        service().notifyNew();
        assertThat(shown).hasSize(1);

        // Otro servicio con el mismo almacén guardado = SocialHub reiniciado
        service().notifyNew();

        assertThat(shown).hasSize(1);
    }

    @Test
    void anAlertThatNoLongerExistsIsForgottenAndNoticesAgainIfItComesBack() {
        var reel = alert("p1", "Reel");
        current.add(reel);
        current.add(alert("p2", "Carrusel"));
        var service = service();
        service.notifyNew();
        assertThat(store.saved).hasSize(2);

        current.remove(reel); // se resolvió
        service.notifyNew();
        assertThat(store.saved).containsExactly(alert("p2", "Carrusel").identity());
        assertThat(shown).hasSize(2);

        current.add(reel); // vuelve a pasar
        service.notifyNew();
        assertThat(shown).hasSize(3);
        assertThat(shown.get(2).message()).isEqualTo("Reel. Detalle");

        current.clear();
        service.notifyNew();
        assertThat(store.saved).isEmpty();
    }

    @Test
    void theSameAlertTwiceInOneReadNoticesOnce() {
        current.add(alert("p1", "Reel"));
        current.add(alert("p1", "Reel"));

        service().notifyNew();

        assertThat(shown).hasSize(1);
    }

    @Test
    void withTheSwitchOffNothingIsReadNoticedOrSaved() {
        when(settings.desktopAlertsEnabled()).thenReturn(false);
        current.add(alert("p1", "Reel"));
        var service = service();

        service.notifyNew();

        assertThat(shown).isEmpty();
        assertThat(store.saved).isEmpty();
        verify(attention, never()).attention(any());

        // Al volver a activarlo, avisa de lo que sigue pendiente (una vez)
        when(settings.desktopAlertsEnabled()).thenReturn(true);
        service.notifyNew();
        service.notifyNew();
        assertThat(shown).hasSize(1);
    }

    @Test
    void withoutATrayNothingIsReadNoticedOrSaved() {
        tray = false;
        current.add(alert("p1", "Reel"));

        service().notifyNew();

        assertThat(shown).isEmpty();
        assertThat(store.saved).isEmpty();
        verify(attention, never()).attention(any());
    }

    @Test
    void inDemoModeNothingHappens() {
        when(mode.selected()).thenReturn(AppMode.DEMO);
        current.add(alert("p1", "Reel"));

        service().notifyNew();

        assertThat(shown).isEmpty();
        verify(attention, never()).attention(any());
    }

    @Test
    void aFailingBalloonNeverBreaksTheRoundNorRepeatsEveryMinute() {
        failShow = true;
        current.add(alert("p1", "Reel"));
        var service = service();

        service.notifyNew(); // no lanza

        failShow = false;
        service.notifyNew();
        assertThat(shown).isEmpty();
        assertThat(store.saved).hasSize(1);
    }

    @Test
    void aFailureReadingTheFactoryNeverBreaksTheTask() {
        when(attention.attention(any())).thenThrow(new IllegalStateException("base de datos caída"));

        service().notifyNew(); // no lanza

        assertThat(shown).isEmpty();
    }

    @Test
    void manyNewAlertsAtOnceGiveOneSummaryAndAreAllRemembered() {
        for (int i = 0; i < 6; i++) current.add(alert("p" + i, "Reel " + i));
        var service = service();

        service.notifyNew();
        service.notifyNew();

        assertThat(shown).hasSize(1);
        assertThat(store.saved).hasSize(6);
    }
}
