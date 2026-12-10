package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.PubloraConnection.Choice;
import com.socialhub.publishing.PubloraConnection.Gap;
import com.socialhub.publishing.PubloraConnection.Status;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.PubloraAccount;
import com.socialhub.publishing.domain.PubloraAccountRepository;
import com.socialhub.publishing.domain.PubloraConnectionInfo;
import com.socialhub.publishing.domain.PubloraException;
import com.socialhub.publishing.domain.PubloraGateway;
import com.socialhub.publishing.domain.SecretStore;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/**
 * Clave de Publora y cuentas de cada marca: qué se guarda, qué se rechaza y en qué orden se comprueba. Sin Spring: el
 * almacén de secretos, Publora, las cuentas y el resto de puertos son mocks de Mockito.
 */
class PubloraServiceTest {

    private static final String KEY = PubloraRoute.KEY;
    private static final String VALUE = "clave-de-prueba-1234";
    private static final String BRAND = "marca";
    private static final PubloraConnectionInfo CONNECTION =
            new PubloraConnectionInfo("instagram-1", "instagram", "@marca", "Marca", true);

    private final SecretStore secrets = mock(SecretStore.class);
    private final PubloraGateway publora = mock(PubloraGateway.class);
    private final PubloraAccountRepository accounts = mock(PubloraAccountRepository.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final PubloraService service = new PubloraService(secrets, publora, accounts, promotions, events);

    @Test
    void withoutKeyTheStatusSaysNotConfiguredAndAsksPublorNothing() {
        when(secrets.get(KEY)).thenReturn(Optional.empty());

        assertThat(service.status()).isEqualTo(new Status(false, null, List.of(), null));
        verifyNoInteractions(publora);
    }

    @Test
    void withKeyTheStatusListsTheConnectionsAndTheLastFourCharacters() {
        when(secrets.get(KEY)).thenReturn(Optional.of(VALUE));
        when(publora.connections(VALUE)).thenReturn(List.of(CONNECTION));

        assertThat(service.status()).isEqualTo(new Status(true, "…1234", List.of(CONNECTION), null));
    }

    @Test
    void aKeyShorterThanFourCharactersShowsAllOfIt() {
        when(secrets.get(KEY)).thenReturn(Optional.of("abc"));
        when(publora.connections("abc")).thenReturn(List.of());

        assertThat(service.status()).isEqualTo(new Status(true, "…abc", List.of(), null));
    }

    @Test
    void aFailingCheckKeepsTheKeyAndSaysWhy() {
        when(secrets.get(KEY)).thenReturn(Optional.of(VALUE));
        when(publora.connections(VALUE)).thenThrow(new PubloraException("sin respuesta"));

        assertThat(service.status()).isEqualTo(new Status(true, "…1234", List.of(), "sin respuesta"));
    }

    @Test
    void aCheckedKeyIsStoredWithoutTheSpacesAroundIt() {
        when(publora.connections(VALUE)).thenReturn(List.of(CONNECTION));

        Status status = service.saveKey("  " + VALUE + "  ");

        verify(secrets).put(KEY, VALUE);
        assertThat(status).isEqualTo(new Status(true, "…1234", List.of(CONNECTION), null));
    }

    @Test
    void aKeyOfTenCharactersIsEnoughButNineIsNot() {
        when(publora.connections("0123456789")).thenReturn(List.of());

        service.saveKey("0123456789");

        verify(secrets).put(KEY, "0123456789");
        assertThatThrownBy(() -> service.saveKey("012345678"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("La clave no tiene buena forma: pégala entera, sin espacios");
    }

    @Test
    void aKeyWithSpacesInsideIsRefusedBeforeAskingPublora() {
        assertThatThrownBy(() -> service.saveKey("abcd efgh ijkl"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("La clave no tiene buena forma: pégala entera, sin espacios");
        verifyNoInteractions(publora);
        verify(secrets, never()).put(anyString(), anyString());
    }

    @Test
    void aKeyThatPublorarefusesIsNotStored() {
        when(publora.connections(VALUE)).thenThrow(new PubloraException("clave no válida"));

        assertThatThrownBy(() -> service.saveKey(VALUE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No se ha guardado: clave no válida");
        verify(secrets, never()).put(anyString(), anyString());
    }

    @Test
    void aDismissedBrandNeedsNothingEvenWithoutKey() {
        when(accounts.dismissed(BRAND)).thenReturn(true);

        assertThat(service.gap(BRAND, Platform.INSTAGRAM)).isEqualTo(Gap.DISMISSED);
        verifyNoInteractions(secrets);
    }

    @Test
    void withoutKeyTheGapIsTheKey() {
        when(secrets.get(KEY)).thenReturn(Optional.empty());

        assertThat(service.gap(BRAND, Platform.INSTAGRAM)).isEqualTo(Gap.NO_KEY);
    }

    @Test
    void withKeyAndAnAccountThereIsNoGap() {
        when(secrets.get(KEY)).thenReturn(Optional.of(VALUE));
        when(accounts.account(BRAND, Platform.INSTAGRAM))
                .thenReturn(Optional.of(new PubloraAccount(Platform.INSTAGRAM, "instagram-1", "instagram · @marca")));

        assertThat(service.gap(BRAND, Platform.INSTAGRAM)).isEqualTo(Gap.NONE);
    }

    @Test
    void withKeyButWithoutAnAccountTheGapIsTheAccount() {
        when(secrets.get(KEY)).thenReturn(Optional.of(VALUE));
        when(accounts.account(BRAND, Platform.INSTAGRAM)).thenReturn(Optional.empty());

        assertThat(service.gap(BRAND, Platform.INSTAGRAM)).isEqualTo(Gap.NO_ACCOUNT);
    }

    @Test
    void deletingTheKeyRemovesItFromTheSecretStore() {
        service.deleteKey();

        verify(secrets).delete(KEY);
    }

    @Test
    void theAccountsOfABrandAreReadAfterCheckingTheBrandExists() {
        PubloraAccount saved = new PubloraAccount(Platform.INSTAGRAM, "instagram-1", "instagram · @marca");
        when(accounts.accounts(BRAND)).thenReturn(List.of(saved));

        assertThat(service.accounts(BRAND)).containsExactly(saved);
        verify(promotions).requireBrand(BRAND);
    }

    @Test
    void anUnknownBrandIsRefusedBeforeReadingItsAccounts() {
        doThrow(new IllegalArgumentException("No existe la marca")).when(promotions).requireBrand("nope");

        assertThatThrownBy(() -> service.accounts("nope")).isInstanceOf(IllegalArgumentException.class).hasMessage("No existe la marca");
        verifyNoInteractions(accounts);
    }

    @Test
    void aBrandHasAccountsOnlyWhenOneIsChosen() {
        PubloraAccount saved = new PubloraAccount(Platform.INSTAGRAM, "instagram-1", "instagram · @marca");
        when(accounts.accounts(BRAND)).thenReturn(List.of(), List.of(saved));

        assertThat(service.hasAccounts(BRAND)).isFalse();
        assertThat(service.hasAccounts(BRAND)).isTrue();
    }

    @Test
    void isDismissedReadsTheBrandsDecision() {
        when(accounts.dismissed(BRAND)).thenReturn(false, true);

        assertThat(service.isDismissed(BRAND)).isFalse();
        assertThat(service.isDismissed(BRAND)).isTrue();
    }

    @Test
    void dismissingChecksTheBrandSavesTheDecisionAndPublishesTheChange() {
        service.setDismissed(BRAND, true);

        verify(promotions).requireBrand(BRAND);
        verify(accounts).setDismissed(BRAND, true);
        verify(events).publishEvent(new FactoryChanged("publora", BRAND));
    }

    @Test
    void aPlatformCanHaveOnlyOneAccount() {
        List<Choice> choices = List.of(new Choice(Platform.INSTAGRAM, "instagram-1"), new Choice(Platform.INSTAGRAM, "instagram-2"));

        assertThatThrownBy(() -> service.saveAccounts(BRAND, choices))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Una sola cuenta por red");
        verify(accounts, never()).replace(anyString(), anyList());
    }

    @Test
    void choosingNoAccountClearsTheBrandsAccountsWithoutTouchingPublora() {
        when(accounts.accounts(BRAND)).thenReturn(List.of());

        assertThat(service.saveAccounts(BRAND, List.of())).isEmpty();

        verify(promotions).requireBrand(BRAND);
        verify(accounts).replace(BRAND, List.of());
        verify(events).publishEvent(new FactoryChanged("publora", BRAND));
        verifyNoInteractions(secrets, publora);
    }

    @Test
    void choosingAccountsNeedsTheKeyFirst() {
        when(secrets.get(KEY)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.saveAccounts(BRAND, List.of(new Choice(Platform.INSTAGRAM, "instagram-1"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Primero pega la clave de la API de Publora");
        verify(accounts, never()).replace(anyString(), anyList());
    }

    @Test
    void choosingAccountsNeedsPublorasAnswer() {
        when(secrets.get(KEY)).thenReturn(Optional.of(VALUE));
        when(publora.connections(VALUE)).thenThrow(new PubloraException("caída"));

        assertThatThrownBy(() -> service.saveAccounts(BRAND, List.of(new Choice(Platform.INSTAGRAM, "instagram-1"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No se pueden comprobar las cuentas: caída");
        verify(accounts, never()).replace(anyString(), anyList());
    }

    @Test
    void anAccountNotConnectedInPubloraIsRefused() {
        when(secrets.get(KEY)).thenReturn(Optional.of(VALUE));
        when(publora.connections(VALUE)).thenReturn(List.of(CONNECTION));

        assertThatThrownBy(() -> service.saveAccounts(BRAND, List.of(new Choice(Platform.INSTAGRAM, "instagram-9"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Esa cuenta no está conectada en Publora: instagram-9");
        verify(accounts, never()).replace(anyString(), anyList());
    }

    @Test
    void anAccountOfAnotherNetworkIsRefused() {
        when(secrets.get(KEY)).thenReturn(Optional.of(VALUE));
        when(publora.connections(VALUE)).thenReturn(List.of(CONNECTION));

        assertThatThrownBy(() -> service.saveAccounts(BRAND, List.of(new Choice(Platform.TIKTOK, "instagram-1"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("«instagram · @marca» no es de TikTok");
        verify(accounts, never()).replace(anyString(), anyList());
    }

    @Test
    void anUnknownBrandIsRefusedBeforeDismissingOrPublishing() {
        doThrow(new IllegalArgumentException("No existe la marca")).when(promotions).requireBrand("nope");

        assertThatThrownBy(() -> service.setDismissed("nope", true))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("No existe la marca");
        verifyNoInteractions(accounts, events);
    }

    @Test
    void anUnknownBrandIsRefusedBeforeChoosingAccounts() {
        doThrow(new IllegalArgumentException("No existe la marca")).when(promotions).requireBrand("nope");

        assertThatThrownBy(() -> service.saveAccounts("nope", List.of(new Choice(Platform.INSTAGRAM, "instagram-1"))))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("No existe la marca");
        verifyNoInteractions(secrets, publora, accounts, events);
    }

    @Test
    void severalNetworksAreSavedInTheOrderChosen() {
        PubloraConnectionInfo tiktok = new PubloraConnectionInfo("tiktok-2", "tiktok", "@marca", null, true);
        when(secrets.get(KEY)).thenReturn(Optional.of(VALUE));
        when(publora.connections(VALUE)).thenReturn(List.of(CONNECTION, tiktok));

        service.saveAccounts(BRAND, List.of(new Choice(Platform.TIKTOK, "tiktok-2"), new Choice(Platform.INSTAGRAM, "instagram-1")));

        verify(accounts).replace(BRAND, List.of(
                new PubloraAccount(Platform.TIKTOK, "tiktok-2", "tiktok · @marca"),
                new PubloraAccount(Platform.INSTAGRAM, "instagram-1", "instagram · @marca")));
        verify(events).publishEvent(new FactoryChanged("publora", BRAND));
    }

    @Test
    void ifTheSecondAccountIsWrongNothingIsSaved() {
        when(secrets.get(KEY)).thenReturn(Optional.of(VALUE));
        when(publora.connections(VALUE)).thenReturn(List.of(CONNECTION));

        assertThatThrownBy(() -> service.saveAccounts(BRAND,
                List.of(new Choice(Platform.INSTAGRAM, "instagram-1"), new Choice(Platform.TIKTOK, "instagram-1"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("«instagram · @marca» no es de TikTok");
        verify(accounts, never()).replace(anyString(), anyList());
        verifyNoInteractions(events);
    }

    @Test
    void aChosenAccountIsStoredWithItsLabelAndReturnedWithTheBrandsAccounts() {
        PubloraAccount saved = new PubloraAccount(Platform.INSTAGRAM, "instagram-1", "instagram · @marca");
        when(secrets.get(KEY)).thenReturn(Optional.of(VALUE));
        when(publora.connections(VALUE)).thenReturn(List.of(CONNECTION));
        when(accounts.accounts(BRAND)).thenReturn(List.of(saved));

        List<PubloraAccount> result = service.saveAccounts(BRAND, List.of(new Choice(Platform.INSTAGRAM, "instagram-1")));

        verify(accounts).replace(BRAND, List.of(saved));
        verify(events).publishEvent(new FactoryChanged("publora", BRAND));
        assertThat(result).containsExactly(saved);
    }
}
