package com.socialhub.factory.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiSentOrders;
import com.socialhub.ai.ClaudeActivity;
import com.socialhub.armory.ArmoryRegistry;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.InstagramConnection;
import com.socialhub.publishing.PubloraConnection;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Las cuatro tarjetas de «Agentes y herramientas» que se deducen sin llamadas externas, y que solo se guardan al cambiar. */
class ServicesWatchUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-27T10:00:00Z");

    private final ArmoryRegistry armory = mock(ArmoryRegistry.class);
    private final AiSentOrders sentOrders = mock(AiSentOrders.class);
    private final ClaudeActivity activity = mock(ClaudeActivity.class);
    private final PubloraConnection publora = mock(PubloraConnection.class);
    private final InstagramConnection instagram = mock(InstagramConnection.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final ServicesWatch watch = new ServicesWatch(armory, sentOrders, activity, publora, instagram, promotions,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private void quiet() {
        when(sentOrders.waiting()).thenReturn(List.of());
        when(activity.lastResult(false)).thenReturn(Optional.empty());
        when(activity.lastResult(true)).thenReturn(Optional.empty());
        when(promotions.brandRefs()).thenReturn(List.of());
        when(instagram.health()).thenReturn(new InstagramConnection.Health("IDLE", "Sin clave"));
    }

    @Test
    void theFirstRefreshRegistersTheFourServicesWithTheirStatusNoteAndCapabilities() {
        quiet();
        watch.refresh();
        verify(armory).registerService(eq("claude-cloud"), eq("Claude en la nube"), any(), eq("IDLE"), eq("Sin encargos todavía"),
                eq(List.of("Propuestas", "Textos", "Especificación")));
        verify(armory).registerService(eq("claude-pc"), eq("Claude en el PC · Publer"), any(), eq("IDLE"), eq("Sin encargos todavía"),
                eq(List.of("Programar en Publer", "Comprobar publicación", "Métricas")));
        verify(armory).registerService(eq("publora"), eq("Publora"), any(), eq("WAITING"), eq("Sin clave"), eq(List.of("Publicar")));
        verify(armory).registerService(eq(InstagramConnection.ARMORY_ID), eq(InstagramConnection.ARMORY_NAME),
                eq(InstagramConnection.ARMORY_DESCRIPTION), eq("IDLE"), eq("Sin clave"), eq(List.of("Publicar", "Instagram")));
    }

    @Test
    void anUnchangedServiceIsNotRegisteredAgainButAChangedOneIs() {
        quiet();
        watch.refresh();
        watch.refresh();
        verify(armory, times(4)).registerService(any(), any(), any(), any(), any(), anyList());

        when(publora.hasKey()).thenReturn(true);
        watch.refresh();
        verify(armory, times(5)).registerService(any(), any(), any(), any(), any(), anyList());
        verify(armory).registerService(eq("publora"), any(), any(), eq("OK"), eq("Conectada"), anyList());
    }

    @Test
    void sameStatusWithADifferentNoteIsAChangeAndSameNoteWithADifferentStatusToo() {
        quiet();
        when(instagram.health()).thenReturn(new InstagramConnection.Health("OK", "A"));
        watch.refresh();
        when(instagram.health()).thenReturn(new InstagramConnection.Health("OK", "B"));
        watch.refresh();
        when(instagram.health()).thenReturn(new InstagramConnection.Health("FAILED", "B"));
        watch.refresh();
        verify(armory, times(3)).registerService(eq(InstagramConnection.ARMORY_ID), any(), any(), any(), any(), anyList());
    }

    @Test
    void publoraIsNotUsedOnlyWhenThereAreBrandsAndAllOfThemDismissedIt() {
        quiet();
        var b1 = new PromotionQueries.BrandRef("b1", "B1");
        var b2 = new PromotionQueries.BrandRef("b2", "B2");
        when(promotions.brandRefs()).thenReturn(List.of(b1, b2));
        when(publora.isDismissed("b1")).thenReturn(true);
        watch.refresh();
        verify(armory).registerService(eq("publora"), any(), any(), eq("WAITING"), eq("Sin clave"), anyList());
        when(publora.isDismissed("b2")).thenReturn(true);
        watch.refresh();
        verify(armory).registerService(eq("publora"), any(), any(), eq("IDLE"), eq("No se usa"), anyList());
    }

    @Test
    void withAKeyAndNoCurrentCheckInstagramIsCheckedOnceAndAFailureDoesNotStopTheRest() {
        quiet();
        when(instagram.hasKey()).thenReturn(true);
        when(instagram.hasCheck()).thenReturn(false);
        when(instagram.check()).thenThrow(new IllegalStateException("Meta caído"));
        watch.refresh();
        verify(instagram).check();
        verify(armory).registerService(eq(InstagramConnection.ARMORY_ID), any(), any(), any(), any(), anyList());
    }

    @Test
    void instagramIsNotCheckedWithoutKeyOrWithACurrentCheck() {
        quiet();
        watch.refresh();
        when(instagram.hasKey()).thenReturn(true);
        when(instagram.hasCheck()).thenReturn(true);
        watch.refresh();
        verify(instagram, never()).check();
    }

    @Test
    void checkRunsTheRefreshAndSwallowsItsFailures() {
        quiet();
        watch.check();
        verify(armory, times(4)).registerService(any(), any(), any(), any(), any(), anyList());

        var broken = mock(AiSentOrders.class);
        when(broken.waiting()).thenThrow(new IllegalStateException("fallo"));
        var other = new ServicesWatch(armory, broken, activity, publora, instagram, promotions, Clock.fixed(NOW, ZoneOffset.UTC));
        other.check();
        verify(armory, times(4)).registerService(any(), any(), any(), any(), any(), anyList());
    }

    @Test
    void cloudStatesFollowTheLastResultAndWhatWasEverSent() {
        var withResult = ServicesWatch.cloud(Optional.of(NOW), false, List.of(), NOW);
        assertThat(withResult.status()).isEqualTo("OK");
        assertThat(withResult.note()).startsWith("Último resultado: ");
        assertThat(ServicesWatch.cloud(Optional.empty(), true, List.of(), NOW)).isEqualTo(new ServicesWatch.Result("WAITING", "Esperando el primer resultado"));
        assertThat(ServicesWatch.cloud(Optional.empty(), false, List.of(), NOW)).isEqualTo(new ServicesWatch.Result("IDLE", "Sin encargos todavía"));
    }

    @Test
    void publoraStates() {
        assertThat(ServicesWatch.publora(true, true)).isEqualTo(new ServicesWatch.Result("OK", "Conectada"));
        assertThat(ServicesWatch.publora(false, true)).isEqualTo(new ServicesWatch.Result("IDLE", "No se usa"));
        assertThat(ServicesWatch.publora(false, false)).isEqualTo(new ServicesWatch.Result("WAITING", "Sin clave"));
    }
}
