package com.socialhub.brandkit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiOrders;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.brandkit.BrandKits;
import com.socialhub.brandkit.KitFixtures;
import com.socialhub.brandkit.domain.BrandKit;
import com.socialhub.brandkit.domain.KitStatus;
import com.socialhub.platform.DomainException;
import com.socialhub.promotion.PromotionQueries;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Pedir el kit de marca y pedir otra versión: a qué promoción se cuelga el encargo y qué se le encarga a Claude. */
class BrandKitRequestUnitTest {

    private final BrandKits kits = mock(BrandKits.class);
    private final AiOrders orders = mock(AiOrders.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final BrandKitRequestService service = new BrandKitRequestService(kits, orders, promotions);

    private void brand(String id, String name, String... promotionIds) {
        when(promotions.promotionIdsOf(id)).thenReturn(List.of(promotionIds));
        when(promotions.brandRefs()).thenReturn(List.of(new PromotionQueries.BrandRef(id, name)));
        when(orders.submit(any(), any(), any(), any(), any())).thenReturn("tarea-1");
    }

    private ArgumentCaptor<List<String>> submitted(String promotionId) {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> inputs = ArgumentCaptor.forClass(List.class);
        verify(orders).submit(eq(promotionId), eq(AiRequestType.BRAND_KIT), any(), any(), inputs.capture());
        return inputs;
    }

    private static BrandKit pending(long id, String sourceTask) {
        return new BrandKit(id, "b", 2, KitStatus.PENDING, KitFixtures.delito(), "{}", null, sourceTask, Instant.EPOCH, null);
    }

    // ------------------------------------------------------------- pedir

    @Test
    void theOnlyPromotionOfTheBrandIsUsedAndTheOrderNamesTheBrandAndPieces() {
        brand("b", "El DeLito", "p1");
        assertThat(service.request("b", null, List.of("cita", " cierre ", "cita"))).isEqualTo("tarea-1");
        verify(promotions).requireBrand("b");
        assertThat(submitted("p1").getValue()).containsExactly("pieza:cita", "pieza:cierre");
        ArgumentCaptor<String> title = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> goal = ArgumentCaptor.forClass(String.class);
        verify(orders).submit(eq("p1"), eq(AiRequestType.BRAND_KIT), title.capture(), goal.capture(), any());
        assertThat(title.getValue()).isEqualTo("Kit de marca · El DeLito");
        assertThat(goal.getValue()).startsWith("Diseña el kit de marca de «El DeLito»: la paleta y las plantillas SVG")
                .contains("contracts/brand-kit.v1.schema.json").endsWith("sigue inputs.template_rules.");
    }

    @Test
    void theBrandIdIsTheNameWhenTheBrandHasNoReference() {
        when(promotions.promotionIdsOf("b")).thenReturn(List.of("p1"));
        when(promotions.brandRefs()).thenReturn(List.of(new PromotionQueries.BrandRef("otra", "Otra")));
        when(orders.submit(any(), any(), any(), any(), any())).thenReturn("t");
        service.request("b", null, List.of("cita"));
        verify(orders).submit(eq("p1"), eq(AiRequestType.BRAND_KIT), eq("Kit de marca · b"), any(), any());
    }

    @Test
    void theChosenPromotionMustBelongToTheBrand() {
        brand("b", "B", "p1", "p2");
        service.request("b", "p2", List.of("historia"));
        submitted("p2");
        assertThatThrownBy(() -> service.request("b", "ajena", List.of("cita"))).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("La promoción «ajena» no es de esta marca.");
    }

    @Test
    void aBlankChoiceFallsBackToTheOnlyPromotionAndSeveralNeedAChoice() {
        brand("b", "B", "p1");
        service.request("b", "  ", List.of("cita"));
        submitted("p1");
        brand("c", "C", "p1", "p2");
        assertThatThrownBy(() -> service.request("c", null, List.of("cita"))).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Elige la promoción de la que cuelga el encargo: la marca tiene 2.");
    }

    @Test
    void aBrandWithoutPromotionsCannotOrderAKit() {
        brand("b", "B");
        assertThatThrownBy(() -> service.request("b", null, List.of("cita"))).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Esta marca aún no tiene ninguna promoción: crea una para poder pedir el kit de marca.");
        verify(orders, never()).submit(any(), any(), any(), any(), any());
    }

    @Test
    void onlyActivePiecesCanBeOrdered() {
        brand("b", "B", "p1");
        assertThatThrownBy(() -> service.request("b", null, List.of("meme"))).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("«meme» no es una pieza que pueda llevar el kit. Piezas válidas: cita, cierre, historia.");
        assertThatThrownBy(() -> service.request("b", null, List.of("nada"))).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("«nada»");
    }

    // ------------------------------------------------------------- rechazar

    @Test
    void rejectingWithoutAnotherVersionOnlyRejects() {
        brand("b", "B", "p1");
        when(kits.pending("b")).thenReturn(Optional.of(pending(5, null)));
        assertThat(service.reject("b", 5, "no me gusta", null, false)).isEmpty();
        verify(promotions).requireBrand("b");
        verify(kits).reject(5, "no me gusta");
        verify(orders, never()).submit(any(), any(), any(), any(), any());
    }

    @Test
    void rejectingTheWrongOrAbsentKitChangesNothing() {
        brand("b", "B", "p1");
        when(kits.pending("b")).thenReturn(Optional.of(pending(5, null)));
        assertThatThrownBy(() -> service.reject("b", 4, "x", null, false)).isInstanceOf(DomainException.class).hasMessage(BrandKit.NOT_PENDING);
        when(kits.pending("b")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.reject("b", 5, "x", null, false)).isInstanceOf(DomainException.class).hasMessage(BrandKit.NOT_PENDING);
        verify(kits, never()).reject(anyLong(), any());
    }

    @Test
    void anotherVersionOrdersTheSamePiecesWithTheCommentAndThePreviousKit() {
        brand("b", "B", "p1");
        when(kits.pending("b")).thenReturn(Optional.of(pending(5, null)));
        when(kits.openOrderPromotion("b")).thenReturn(Optional.empty());
        when(kits.reject(5, "más oscuro")).thenReturn(pending(5, null).withStatus(KitStatus.REJECTED, "más oscuro", null));
        assertThat(service.reject("b", 5, "más oscuro", null, true)).contains("tarea-1");
        assertThat(submitted("p1").getValue()).containsExactly("pieza:cita", "pieza:cierre", "pieza:historia",
                "comentario:más oscuro", "kit-anterior:5");
        ArgumentCaptor<String> goal = ArgumentCaptor.forClass(String.class);
        verify(orders).submit(any(), any(), any(), goal.capture(), any());
        assertThat(goal.getValue()).endsWith(" Es otra versión del kit anterior (inputs.previous_kit): aplica este comentario de Raúl: más oscuro");
    }

    @Test
    void anotherVersionIsRefusedWhileAKitOrderIsOpenAndTheKitStaysPending() {
        brand("b", "B", "p1");
        when(kits.pending("b")).thenReturn(Optional.of(pending(5, null)));
        when(kits.openOrderPromotion("b")).thenReturn(Optional.of("p1"));
        assertThatThrownBy(() -> service.reject("b", 5, "x", null, true)).isInstanceOf(DomainException.class)
                .hasMessage("Ya hay un encargo de kit abierto de esta marca (promoción «p1»): espera a que Claude lo termine antes de pedir otra versión.");
        verify(kits, never()).reject(anyLong(), any());
    }

    @Test
    void anotherVersionUsesThePromotionOfTheRejectedKitsTaskAndFailsBeforeRejectingIfNoneFits() {
        brand("b", "B", "p1", "p2");
        when(kits.pending("b")).thenReturn(Optional.of(pending(5, "tarea-previa")));
        when(kits.openOrderPromotion("b")).thenReturn(Optional.empty());
        when(orders.promotionOf("tarea-previa")).thenReturn(Optional.of("p2"));
        when(kits.reject(5, "c")).thenReturn(pending(5, "tarea-previa").withStatus(KitStatus.REJECTED, "c", null));
        service.reject("b", 5, "c", null, true);
        submitted("p2");
        brand("d", "D", "p1", "p2");
        when(kits.pending("d")).thenReturn(Optional.of(pending(6, "otra")));
        when(kits.openOrderPromotion("d")).thenReturn(Optional.empty());
        when(orders.promotionOf("otra")).thenReturn(Optional.of("ajena"));
        assertThatThrownBy(() -> service.reject("d", 6, "c", null, true)).isInstanceOf(IllegalArgumentException.class);
        verify(kits, never()).reject(eq(6L), any());
    }
}
