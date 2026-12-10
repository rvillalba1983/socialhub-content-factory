package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.promotion.PromotionQueries;
import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.promotion.PromotionQueries.BrandRef;
import com.socialhub.publishing.PublerAccounts;
import com.socialhub.publishing.PublishRouteId;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.PublerAccountRepository;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationRepository;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.PublishJob;
import com.socialhub.publishing.domain.PublishJobRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/**
 * Las cuentas de Publer de cada marca: leerlas, guardarlas, qué falta por indicar, qué cuentas están llenas y a qué
 * publicaciones retenidas se les puede pasar ya a Publora. Sin Spring: los puertos son mocks de Mockito.
 */
class PublerAccountServiceTest {

    static final Instant NOW = Instant.now();
    static final String SHARED = "Lito · Litoques · El DeLito";

    private final PublerAccountRepository accounts = mock(PublerAccountRepository.class);
    private final PubloraService publora = mock(PubloraService.class);
    private final PublishingEngine engine = mock(PublishingEngine.class);
    private final PublishJobRepository jobs = mock(PublishJobRepository.class);
    private final PublicationRepository publications = mock(PublicationRepository.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final List<PublishJob> held = new ArrayList<>();

    private PublerAccountService service() {
        return new PublerAccountService(accounts, publora, engine, jobs, publications, promotions, events);
    }

    @BeforeEach
    void twoBrands() {
        when(promotions.brandRefs()).thenReturn(List.of(new BrandRef("el-delito", "El DeLito"), new BrandRef("litoques", "Litoques")));
        when(promotions.brandOf("promo-delito")).thenReturn("el-delito");
        when(promotions.brandOf("promo-litoques")).thenReturn("litoques");
        when(jobs.withStatus(any())).thenAnswer(i -> held);
        // Las dos marcas comparten la de TikTok (el nombre, escrito distinto)
        when(accounts.account("el-delito", Platform.TIKTOK)).thenReturn(Optional.of(SHARED));
        when(accounts.account("litoques", Platform.TIKTOK)).thenReturn(Optional.of(" " + SHARED.toLowerCase() + " "));
        when(accounts.account("litoques", Platform.INSTAGRAM)).thenReturn(Optional.of("Litoques"));
        when(accounts.account("el-delito", Platform.INSTAGRAM)).thenReturn(Optional.empty());
        for (var brand : List.of("el-delito", "litoques")) {
            for (var platform : Platform.values()) when(publora.gap(brand, platform)).thenReturn(PubloraService.Gap.NO_ACCOUNT);
        }
    }

    private void heldPublication(String id, String promotion, Platform platform) {
        var p = Publication.builder().id(id).promotionId(promotion).platform(platform).type("Vídeo").title(id)
                .scheduledOn(LocalDate.now().plusDays(20)).scheduledTime(LocalTime.NOON).status(PublicationStatus.SCHEDULED).build();
        when(publications.findById(id)).thenReturn(Optional.of(p));
        held.add(new PublishJob(id, PublishJob.Status.HELD, 1, "Publer", null, List.of(), null, null, NOW, 1, "x", null, null, null,
                List.of(), NOW, NOW, 0));
    }

    @Test
    void theFullAccountAddsUpTheHeldOnesOfAllTheBrandsThatShareIt() {
        heldPublication("a", "promo-delito", Platform.TIKTOK);
        heldPublication("b", "promo-litoques", Platform.TIKTOK);
        heldPublication("c", "promo-litoques", Platform.INSTAGRAM);
        var full = service().full();
        assertThat(full).hasSize(2);
        var tiktok = full.getFirst();
        assertThat(tiktok.accountName()).isEqualTo(SHARED);
        assertThat(tiktok.platform()).isEqualTo("TIKTOK");
        assertThat(tiktok.waiting()).isEqualTo(2);
        // Sin Publora en ninguna: no se puede pasar nada y se dice para quién falta
        assertThat(tiktok.movable()).isZero();
        assertThat(tiktok.withoutPublora()).containsExactly("El DeLito/TikTok", "Litoques/TikTok");
        assertThat(full.get(1).accountName()).isEqualTo("Litoques");
    }

    @Test
    void aHeldOneWithoutAccountIsNotAFullAccount() {
        heldPublication("d", "promo-delito", Platform.INSTAGRAM);
        assertThat(service().full()).isEmpty();
    }

    @Test
    void onlyThoseOfThatAccountWithPubloraMoveAndTheOthersStayHeld() {
        heldPublication("a", "promo-delito", Platform.TIKTOK);
        heldPublication("b", "promo-litoques", Platform.TIKTOK);
        heldPublication("c", "promo-litoques", Platform.INSTAGRAM);
        // Publora solo está configurada para El DeLito/TikTok y para Litoques/Instagram
        when(publora.gap("el-delito", Platform.TIKTOK)).thenReturn(PubloraService.Gap.NONE);
        when(publora.gap("litoques", Platform.INSTAGRAM)).thenReturn(PubloraService.Gap.NONE);
        when(engine.moveHeld(anyString(), any())).thenReturn(true);

        var tiktok = service().full().getFirst();
        assertThat(tiktok.movable()).isEqualTo(1);
        assertThat(tiktok.withoutPublora()).containsExactly("Litoques/TikTok");

        int moved = service().moveToPublora(SHARED.toUpperCase(), Platform.TIKTOK);

        assertThat(moved).isEqualTo(1);
        verify(engine).moveHeld("a", PublishRouteId.PUBLORA);
        verify(engine, never()).moveHeld("b", PublishRouteId.PUBLORA); // sin Publora
        verify(engine, never()).moveHeld("c", PublishRouteId.PUBLORA); // otra cuenta y red
    }

    @Test
    void bothBrandsSharingTheAccountMoveTogetherWhenBothHavePublora() {
        heldPublication("a", "promo-delito", Platform.TIKTOK);
        heldPublication("b", "promo-litoques", Platform.TIKTOK);
        when(publora.gap("el-delito", Platform.TIKTOK)).thenReturn(PubloraService.Gap.NONE);
        when(publora.gap("litoques", Platform.TIKTOK)).thenReturn(PubloraService.Gap.NONE);
        when(engine.moveHeld(anyString(), any())).thenReturn(true);
        assertThat(service().moveToPublora(SHARED, Platform.TIKTOK)).isEqualTo(2);
    }

    @Test
    void withoutPubloraForAnyOfThemNothingMovesAndItSaysSo() {
        heldPublication("a", "promo-delito", Platform.TIKTOK);
        assertThatThrownBy(() -> service().moveToPublora(SHARED, Platform.TIKTOK))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Publora");
        verify(engine, never()).moveHeld(anyString(), any());
    }

    // ------------------------------------------------------------------ Leer las cuentas

    @Test
    void theAccountsOfABrandAreReadAfterCheckingTheBrandExists() {
        when(accounts.accounts("litoques")).thenReturn(Map.of(Platform.INSTAGRAM, "Litoques"));

        assertThat(service().accounts("litoques")).isEqualTo(Map.of(Platform.INSTAGRAM, "Litoques"));
        verify(promotions).requireBrand("litoques");
    }

    @Test
    void theAccountsOfAnUnknownBrandAreNotRead() {
        org.mockito.Mockito.doThrow(new IllegalArgumentException("No existe la marca")).when(promotions).requireBrand("nada");

        assertThatThrownBy(() -> service().accounts("nada")).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(accounts);
    }

    @Test
    void theAccountForABrandAndNetworkIsWhatTheRepositoryHas() {
        assertThat(service().accountFor("litoques", Platform.INSTAGRAM)).contains("Litoques");
        assertThat(service().accountFor("el-delito", Platform.INSTAGRAM)).isEmpty();
    }

    // ------------------------------------------------------------------ Qué falta por indicar

    @Test
    void missingCountsTheHeldOnesOfBrandsAndNetworksWithoutAnAccount() {
        heldPublication("a", "promo-delito", Platform.INSTAGRAM);
        heldPublication("b", "promo-delito", Platform.INSTAGRAM);
        heldPublication("c", "promo-delito", Platform.TIKTOK); // esa sí tiene cuenta
        heldPublication("d", "promo-litoques", Platform.INSTAGRAM); // esa sí tiene cuenta

        var missing = service().missing();

        assertThat(missing).containsExactly(new PublerAccounts.Missing("el-delito", "INSTAGRAM", "Instagram", 2));
        verify(jobs).withStatus(EnumSet.of(PublishJob.Status.HELD));
    }

    @Test
    void missingKeepsABrandAndNetworkPairSeparateFromTheOthers() {
        when(accounts.account("litoques", Platform.INSTAGRAM)).thenReturn(Optional.empty());
        heldPublication("a", "promo-delito", Platform.INSTAGRAM);
        heldPublication("b", "promo-litoques", Platform.INSTAGRAM);
        when(accounts.account("el-delito", Platform.TIKTOK)).thenReturn(Optional.empty());
        heldPublication("c", "promo-delito", Platform.TIKTOK);

        assertThat(service().missing()).containsExactly(
                new PublerAccounts.Missing("el-delito", "INSTAGRAM", "Instagram", 1),
                new PublerAccounts.Missing("litoques", "INSTAGRAM", "Instagram", 1),
                new PublerAccounts.Missing("el-delito", "TIKTOK", "TikTok", 1));
    }

    @Test
    void aHeldJobWhosePublicationIsGoneIsIgnored() {
        held.add(new PublishJob("fantasma", PublishJob.Status.HELD, 1, "Publer", null, List.of(), null, null, NOW, 1, "x", null,
                null, null, List.of(), NOW, NOW, 0));
        heldPublication("a", "promo-delito", Platform.INSTAGRAM);

        assertThat(service().missing()).containsExactly(new PublerAccounts.Missing("el-delito", "INSTAGRAM", "Instagram", 1));
        assertThat(service().full()).isEmpty();
        when(publora.gap(anyString(), any())).thenReturn(PubloraService.Gap.NONE);
        assertThatThrownBy(() -> service().moveToPublora(SHARED, Platform.TIKTOK)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void withNothingHeldNothingIsMissing() {
        assertThat(service().missing()).isEmpty();
    }

    @Test
    void unsetListsTheNetworksWithoutAccountWithNoHeldOnes() {
        when(accounts.accounts("litoques")).thenReturn(Map.of(Platform.INSTAGRAM, "Litoques"));
        when(accounts.accounts("nueva")).thenReturn(Map.of());

        assertThat(service().unset("litoques")).containsExactly(new PublerAccounts.Missing("litoques", "TIKTOK", "TikTok", 0));
        assertThat(service().unset("nueva")).containsExactly(
                new PublerAccounts.Missing("nueva", "INSTAGRAM", "Instagram", 0),
                new PublerAccounts.Missing("nueva", "TIKTOK", "TikTok", 0));
    }

    @Test
    void unsetIsEmptyWhenEveryNetworkHasAnAccount() {
        when(accounts.accounts("litoques")).thenReturn(Map.of(Platform.INSTAGRAM, "a", Platform.TIKTOK, "b"));

        assertThat(service().unset("litoques")).isEmpty();
    }

    // ------------------------------------------------------------------ Cuentas llenas y pasar a Publora

    @Test
    void whenABrandIdIsRepeatedTheFirstNameIsShown() {
        when(promotions.brandRefs()).thenReturn(List.of(new BrandRef("el-delito", "Primero"), new BrandRef("el-delito", "Segundo")));
        heldPublication("a", "promo-delito", Platform.TIKTOK);

        assertThat(service().full().getFirst().withoutPublora()).containsExactly("Primero/TikTok");
    }

    @Test
    void anUnknownBrandIsShownByItsId() {
        when(promotions.brandRefs()).thenReturn(List.of());
        heldPublication("a", "promo-delito", Platform.TIKTOK);

        assertThat(service().full().getFirst().withoutPublora()).containsExactly("el-delito/TikTok");
    }

    @Test
    void movingTellsTheFactoryWhichAccountChanged() {
        heldPublication("a", "promo-delito", Platform.TIKTOK);
        when(publora.gap("el-delito", Platform.TIKTOK)).thenReturn(PubloraService.Gap.NONE);
        when(engine.moveHeld("a", PublishRouteId.PUBLORA)).thenReturn(true);

        service().moveToPublora(SHARED.toUpperCase(), Platform.TIKTOK);

        verify(events).publishEvent((Object) new FactoryChanged("publer", SHARED.toUpperCase()));
    }

    @Test
    void aHeldOneThatTheEngineCannotMoveIsNotCounted() {
        heldPublication("a", "promo-delito", Platform.TIKTOK);
        heldPublication("b", "promo-litoques", Platform.TIKTOK);
        heldPublication("c", "promo-delito", Platform.TIKTOK);
        when(publora.gap(anyString(), any())).thenReturn(PubloraService.Gap.NONE);
        when(engine.moveHeld("a", PublishRouteId.PUBLORA)).thenReturn(true);
        when(engine.moveHeld("b", PublishRouteId.PUBLORA)).thenReturn(false);
        when(engine.moveHeld("c", PublishRouteId.PUBLORA)).thenReturn(true);

        assertThat(service().moveToPublora(SHARED, Platform.TIKTOK)).isEqualTo(2);
    }

    @Test
    void nothingMovingTellsNobody() {
        heldPublication("a", "promo-delito", Platform.TIKTOK);

        assertThatThrownBy(() -> service().moveToPublora(SHARED, Platform.TIKTOK))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Ninguna publicación en espera de esa cuenta tiene Publora configurada");
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void aBrandWithoutAnAccountOnThatNetworkNeverMoves() {
        heldPublication("a", "promo-delito", Platform.INSTAGRAM); // El DeLito no tiene cuenta en Instagram
        when(publora.gap(anyString(), any())).thenReturn(PubloraService.Gap.NONE);

        assertThatThrownBy(() -> service().moveToPublora("Litoques", Platform.INSTAGRAM)).isInstanceOf(IllegalArgumentException.class);
        verify(engine, never()).moveHeld(anyString(), any());
    }

    // ------------------------------------------------------------------ Guardar las cuentas

    @Test
    void saveReplacesTheAccountsWithOneNormalizedNamePerNetwork() {
        when(accounts.accounts("litoques")).thenReturn(Map.of(Platform.INSTAGRAM, "Litoques  Oficial"));

        var result = service().save("litoques", List.of(
                new PublerAccounts.Choice(Platform.INSTAGRAM, "  Litoques \t  Oficial  "),
                new PublerAccounts.Choice(Platform.TIKTOK, "Lito")));

        verify(promotions).requireBrand("litoques");
        verify(accounts).replace("litoques", Map.of(Platform.INSTAGRAM, "Litoques Oficial", Platform.TIKTOK, "Lito"));
        verify(events).publishEvent((Object) new FactoryChanged("publer", "litoques"));
        assertThat(result).isEqualTo(Map.of(Platform.INSTAGRAM, "Litoques  Oficial"));
    }

    @Test
    void anEmptyOrMissingNameTakesTheNetworkOut() {
        service().save("litoques", List.of(
                new PublerAccounts.Choice(Platform.INSTAGRAM, "   "),
                new PublerAccounts.Choice(Platform.TIKTOK, null)));

        verify(accounts).replace("litoques", Map.of());
    }

    @Test
    void twoAccountsForTheSameNetworkAreRefusedEvenIfTheFirstIsEmpty() {
        assertThatThrownBy(() -> service().save("litoques", List.of(
                new PublerAccounts.Choice(Platform.INSTAGRAM, ""),
                new PublerAccounts.Choice(Platform.INSTAGRAM, "Litoques"))))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Una sola cuenta por red");
        verify(accounts, never()).replace(anyString(), any());
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void aNameOfTheMaximumLengthIsAcceptedAndOneLongerIsNot() {
        String max = "a".repeat(PublerAccountService.MAX_NAME);

        service().save("litoques", List.of(new PublerAccounts.Choice(Platform.INSTAGRAM, max)));
        verify(accounts).replace("litoques", Map.of(Platform.INSTAGRAM, max));

        assertThatThrownBy(() -> service().save("litoques", List.of(new PublerAccounts.Choice(Platform.TIKTOK, max + "a"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El nombre de la cuenta es demasiado largo (máximo 120)");
        verify(accounts, never()).replace(eq("litoques"), eq(Map.of(Platform.TIKTOK, max + "a")));
    }

    @Test
    void theLengthIsCountedAfterNormalizingTheSpaces() {
        // 129 con solo recortar los extremos, 120 una vez juntados los espacios de dentro: cabe
        String name = "a".repeat(104) + " ".repeat(10) + "b".repeat(15);

        service().save("litoques", List.of(new PublerAccounts.Choice(Platform.INSTAGRAM, "  " + name + "  ")));

        verify(accounts).replace("litoques", Map.of(Platform.INSTAGRAM, "a".repeat(104) + " " + "b".repeat(15)));
    }

    @Test
    void savingForAnUnknownBrandChangesNothing() {
        org.mockito.Mockito.doThrow(new IllegalArgumentException("No existe la marca")).when(promotions).requireBrand("nada");

        assertThatThrownBy(() -> service().save("nada", List.of())).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(accounts);
        verify(events, never()).publishEvent(any(Object.class));
    }
}
