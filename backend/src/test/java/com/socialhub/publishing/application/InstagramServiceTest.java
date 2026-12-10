package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.socialhub.armory.ArmoryRegistry;
import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.promotion.PromotionQueries.BrandRef;
import com.socialhub.publishing.InstagramConnection;
import com.socialhub.publishing.domain.InstagramAccount;
import com.socialhub.publishing.domain.InstagramAccountInfo;
import com.socialhub.publishing.domain.InstagramAccountRepository;
import com.socialhub.publishing.domain.InstagramException;
import com.socialhub.publishing.domain.InstagramGateway;
import com.socialhub.publishing.domain.InstagramIdentity;
import com.socialhub.publishing.domain.InstagramQuota;
import com.socialhub.publishing.domain.SecretStore;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/**
 * La API oficial de Instagram sin Spring: la clave del sistema, la comprobación con Meta, la cuenta de cada marca, la
 * tarjeta de «Agentes y herramientas» y la armería. Meta, los repositorios y la armería se simulan con Mockito.
 */
class InstagramServiceTest {

    static final String KEY = "clave-de-prueba-123";
    static final String NOT_CONNECTED = "Sin conexión: pulsa «Conectar con Instagram» o pega la clave en esta tarjeta";
    static final List<String> CAPABILITIES = List.of("Publicar", "Instagram");

    SecretStore secrets = mock(SecretStore.class);
    InstagramCredentials credentials = mock(InstagramCredentials.class);
    InstagramGateway instagram = mock(InstagramGateway.class);
    InstagramAccountRepository accounts = mock(InstagramAccountRepository.class);
    PromotionQueries promotions = mock(PromotionQueries.class);
    ArmoryRegistry armory = mock(ArmoryRegistry.class);
    ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    InstagramService service;

    @BeforeEach
    void setUp() {
        service = new InstagramService(secrets, credentials, instagram, accounts, promotions, armory, events);
    }

    // ------------------------------------------------------------------ Ayudas

    private void verifyArmory(String status, String note) {
        verify(armory).registerService(InstagramConnection.ARMORY_ID, InstagramConnection.ARMORY_NAME,
                InstagramConnection.ARMORY_DESCRIPTION, status, note, CAPABILITIES);
    }

    /** Hay clave: la del sistema, y Meta la acepta. */
    private void haveKey() {
        when(credentials.activeToken()).thenReturn(Optional.of(KEY));
    }

    private static InstagramCredentials.Connection connection(Instant expiresAt) {
        return new InstagramCredentials.Connection("t", expiresAt, "Raúl", List.of());
    }

    // ------------------------------------------------------------------ Estado

    @Test
    void statusSaysNothingIsConfiguredWithoutAKey() {
        when(secrets.get(InstagramRoute.KEY)).thenReturn(Optional.empty());

        assertThat(service.status()).isEqualTo(new InstagramConnection.Status(false, null));
    }

    @Test
    void statusShowsTheLastFourCharactersOfTheKey() {
        when(secrets.get(InstagramRoute.KEY)).thenReturn(Optional.of("abcdefghij"));

        assertThat(service.status()).isEqualTo(new InstagramConnection.Status(true, "…ghij"));
    }

    @Test
    void statusOfAShortKeyShowsTheWholeKey() {
        when(secrets.get(InstagramRoute.KEY)).thenReturn(Optional.of("abc"));

        assertThat(service.status()).isEqualTo(new InstagramConnection.Status(true, "…abc"));
    }

    @Test
    void hasKeyIsFalseWithoutAnyKey() {
        assertThat(service.hasKey()).isFalse();
    }

    @Test
    void hasKeyIsTrueWithAKey() {
        haveKey();

        assertThat(service.hasKey()).isTrue();
    }

    @Test
    void hasCheckIsFalseUntilACheckRuns() {
        assertThat(service.hasCheck()).isFalse();
    }

    // ------------------------------------------------------------------ Guardar y borrar la clave

    @Test
    void saveKeyRefusesKeysShorterThanTenCharacters() {
        assertThatThrownBy(() -> service.saveKey("123456789"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("La clave no tiene buena forma: pégala entera, sin espacios");
        verifyNoInteractions(instagram);
        verify(secrets, never()).put(anyString(), anyString());
    }

    @Test
    void saveKeyAcceptsATenCharacterKey() {
        when(instagram.me("abcdefghij")).thenReturn(new InstagramIdentity("1", "Raúl"));

        assertThat(service.saveKey("abcdefghij")).isEqualTo(new InstagramConnection.Status(true, "…ghij"));
        verify(secrets).put(InstagramRoute.KEY, "abcdefghij");
    }

    @Test
    void saveKeyRefusesKeysWithSpacesInside() {
        assertThatThrownBy(() -> service.saveKey("abcde fghijk"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("La clave no tiene buena forma: pégala entera, sin espacios");
        verifyNoInteractions(instagram);
    }

    @Test
    void saveKeyStripsTheEdgesBeforeCheckingAndSavingIt() {
        when(instagram.me("abcdefghijkl")).thenReturn(new InstagramIdentity("1", "Raúl"));

        assertThat(service.saveKey("  abcdefghijkl  ")).isEqualTo(new InstagramConnection.Status(true, "…ijkl"));
        verify(instagram).me("abcdefghijkl");
        verify(secrets).put(InstagramRoute.KEY, "abcdefghijkl");
    }

    @Test
    void saveKeyReportsAMetaRefusalWithoutSavingIt() {
        when(instagram.me(KEY)).thenThrow(new InstagramException(InstagramException.Kind.REJECTED, "clave inválida"));

        assertThatThrownBy(() -> service.saveKey(KEY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No se ha guardado: clave inválida");
        verify(secrets, never()).put(anyString(), anyString());
        verify(armory, never()).registerService(anyString(), anyString(), anyString(), anyString(), anyString(), anyList());
    }

    @Test
    void saveKeyStoresTheKeyAndRefreshesTheArmory() {
        haveKey();
        when(instagram.me(KEY)).thenReturn(new InstagramIdentity("1", "Raúl"));

        service.saveKey(KEY);

        verify(secrets).put(InstagramRoute.KEY, KEY);
        verifyArmory("WAITING", "Clave de usuario del sistema, sin comprobar todavía");
    }

    @Test
    void deleteKeyRemovesTheKeyAndRefreshesTheArmory() {
        service.deleteKey();

        verify(secrets).delete(InstagramRoute.KEY);
        verifyArmory("IDLE", NOT_CONNECTED);
    }

    @Test
    void aBrokenArmoryDoesNotStopTheKeyFromBeingDeleted() {
        doThrow(new IllegalStateException("armería caída"))
                .when(armory).registerService(anyString(), anyString(), anyString(), anyString(), anyString(), anyList());

        assertThatCode(() -> service.deleteKey()).doesNotThrowAnyException();
        verify(secrets).delete(InstagramRoute.KEY);
    }

    // ------------------------------------------------------------------ Comprobar

    @Test
    void checkNeedsAKeyFirst() {
        assertThatThrownBy(() -> service.check())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Primero conecta con Instagram o pega la clave de usuario del sistema de Meta");
        verifyNoInteractions(instagram);
    }

    @Test
    void checkReadsEachBrandsAccountAndQuota() {
        haveKey();
        when(instagram.me(KEY)).thenReturn(new InstagramIdentity("1", "Raúl"));
        when(promotions.brandRefs()).thenReturn(List.of(new BrandRef("b1", "Marca Uno")));
        when(accounts.account("b1")).thenReturn(Optional.of(new InstagramAccount("17", "viejo")));
        when(instagram.account(KEY, "17")).thenReturn(new InstagramAccountInfo("17", "marca"));
        when(instagram.publishingLimit(KEY, "17")).thenReturn(new InstagramQuota(3, 25));

        InstagramConnection.Check check = service.check();

        assertThat(check).isEqualTo(new InstagramConnection.Check(true, "Raúl", null,
                List.of(new InstagramConnection.BrandCheck("b1", "Marca Uno", "marca", 3, 25, null))));
        assertThat(service.hasCheck()).isTrue();
        verifyArmory("OK", "Clave de usuario del sistema · @marca 3/25");
    }

    @Test
    void checkLeavesOutBrandsWithoutAnAccount() {
        haveKey();
        when(instagram.me(KEY)).thenReturn(new InstagramIdentity("1", "Raúl"));
        when(promotions.brandRefs()).thenReturn(List.of(new BrandRef("b1", "Marca Uno"), new BrandRef("b2", "Sin cuenta")));
        when(accounts.account("b1")).thenReturn(Optional.of(new InstagramAccount("17", "viejo")));
        when(instagram.account(KEY, "17")).thenReturn(new InstagramAccountInfo("17", "marca"));
        when(instagram.publishingLimit(KEY, "17")).thenReturn(new InstagramQuota(3, 25));

        InstagramConnection.Check check = service.check();

        assertThat(check.brands()).containsExactly(
                new InstagramConnection.BrandCheck("b1", "Marca Uno", "marca", 3, 25, null));
        assertThat(check.ok()).isTrue();
    }

    @Test
    void aMetaFailureIsRecordedAsTheErrorAndNoBrandIsQueried() {
        haveKey();
        when(instagram.me(KEY)).thenThrow(new InstagramException(InstagramException.Kind.UNCERTAIN, "sin respuesta"));
        when(promotions.brandRefs()).thenReturn(List.of(new BrandRef("b1", "Marca Uno")));
        when(accounts.account("b1")).thenReturn(Optional.of(new InstagramAccount("17", "marca")));

        InstagramConnection.Check check = service.check();

        assertThat(check.ok()).isFalse();
        assertThat(check.error()).isEqualTo("sin respuesta");
        assertThat(check.brands()).containsExactly(
                new InstagramConnection.BrandCheck("b1", "Marca Uno", "marca", null, null, "no se ha podido comprobar"));
        verify(instagram, never()).account(anyString(), anyString());
    }

    @Test
    void aMetaFailureWithoutAMessageIsNamedByItsType() {
        haveKey();
        when(instagram.me(KEY)).thenThrow(new IllegalStateException());

        InstagramConnection.Check check = service.check();

        assertThat(check.ok()).isFalse();
        assertThat(check.error()).isEqualTo("java.lang.IllegalStateException");
    }

    @Test
    void aBrandFailureIsItsOwnRowAndTheOthersStillCount() {
        haveKey();
        when(instagram.me(KEY)).thenReturn(new InstagramIdentity("1", "Raúl"));
        when(promotions.brandRefs()).thenReturn(List.of(new BrandRef("b1", "Marca Uno"), new BrandRef("b2", "Otra")));
        when(accounts.account("b1")).thenReturn(Optional.of(new InstagramAccount("17", "marca")));
        when(accounts.account("b2")).thenReturn(Optional.of(new InstagramAccount("18", "otra-vieja")));
        when(instagram.account(KEY, "17")).thenReturn(new InstagramAccountInfo("17", "marca"));
        when(instagram.publishingLimit(KEY, "17")).thenReturn(new InstagramQuota(3, 25));
        when(instagram.account(KEY, "18")).thenReturn(new InstagramAccountInfo("18", "otra"));
        when(instagram.publishingLimit(KEY, "18")).thenThrow(new RuntimeException("cupo no disponible"));

        InstagramConnection.Check check = service.check();

        assertThat(check.ok()).isFalse();
        assertThat(check.brands()).containsExactly(
                new InstagramConnection.BrandCheck("b1", "Marca Uno", "marca", 3, 25, null),
                new InstagramConnection.BrandCheck("b2", "Otra", "otra-vieja", null, null, "cupo no disponible"));
    }

    @Test
    void aBrandFailureWithoutAMessageIsNamedByItsType() {
        haveKey();
        when(instagram.me(KEY)).thenReturn(new InstagramIdentity("1", "Raúl"));
        when(promotions.brandRefs()).thenReturn(List.of(new BrandRef("b1", "Marca Uno")));
        when(accounts.account("b1")).thenReturn(Optional.of(new InstagramAccount("17", "marca")));
        when(instagram.account(KEY, "17")).thenReturn(new InstagramAccountInfo("17", "marca"));
        when(instagram.publishingLimit(KEY, "17")).thenThrow(new IllegalStateException());

        InstagramConnection.Check check = service.check();

        assertThat(check.brands()).containsExactly(
                new InstagramConnection.BrandCheck("b1", "Marca Uno", "marca", null, null, "java.lang.IllegalStateException"));
    }

    @Test
    void checkIsOkWhenEveryBrandIsOkAndNamesTheConnectedAccount() {
        haveKey();
        when(instagram.me(KEY)).thenReturn(new InstagramIdentity("1", "Raúl"));
        when(promotions.brandRefs()).thenReturn(List.of(new BrandRef("b1", "Marca Uno")));
        when(accounts.account("b1")).thenReturn(Optional.of(new InstagramAccount("17", "marca")));
        when(instagram.account(KEY, "17")).thenReturn(new InstagramAccountInfo("17", "marca"));
        when(instagram.publishingLimit(KEY, "17")).thenReturn(new InstagramQuota(0, 25));

        InstagramConnection.Check check = service.check();

        assertThat(check.ok()).isTrue();
        assertThat(check.name()).isEqualTo("Raúl");
    }

    // ------------------------------------------------------------------ Tarjeta: health()

    @Test
    void healthIsIdleWithoutKeyOrConnection() {
        assertThat(service.health()).isEqualTo(new InstagramConnection.Health("IDLE", NOT_CONNECTED));
    }

    @Test
    void healthAsksForARenewalWhenTheConnectionExpired() {
        when(credentials.connection()).thenReturn(Optional.of(connection(Instant.parse("2026-12-31T23:30:00Z"))));

        // 23:30 UTC del 31 de diciembre son ya el 1 de enero en Madrid: la fecha va en hora de Madrid.
        assertThat(service.health()).isEqualTo(new InstagramConnection.Health("FAILED",
                "La conexión con Meta caducó el 1/1/2027: pulsa «Renovar conexión»"));
    }

    @Test
    void healthIsWaitingForTheFirstCheckWithAConnection() {
        haveKey();
        var conn = connection(Instant.parse("2027-01-30T12:00:00Z"));
        when(credentials.connection()).thenReturn(Optional.of(conn));
        when(credentials.validConnection()).thenReturn(Optional.of(conn));

        assertThat(service.health()).isEqualTo(new InstagramConnection.Health("WAITING",
                "Conectado con Meta · caduca el 30/1/2027, sin comprobar todavía"));
    }

    @Test
    void healthIsWaitingForTheFirstCheckWithTheSystemKey() {
        haveKey();

        assertThat(service.health()).isEqualTo(new InstagramConnection.Health("WAITING",
                "Clave de usuario del sistema, sin comprobar todavía"));
    }

    @Test
    void healthShowsTheMetaErrorOfTheLastCheck() {
        haveKey();
        when(instagram.me(KEY)).thenThrow(new InstagramException(InstagramException.Kind.REJECTED, "clave caducada"));
        service.check();

        assertThat(service.health()).isEqualTo(new InstagramConnection.Health("FAILED",
                "Meta no acepta la clave: clave caducada"));
    }

    @Test
    void healthSaysNoBrandHasAnAccountYet() {
        haveKey();
        when(instagram.me(KEY)).thenReturn(new InstagramIdentity("1", "Raúl"));
        service.check();

        assertThat(service.health()).isEqualTo(new InstagramConnection.Health("OK",
                "Clave de usuario del sistema · ninguna marca tiene aún su cuenta"));
    }

    @Test
    void healthListsEveryBrandWithItsQuotaOrError() {
        haveKey();
        when(instagram.me(KEY)).thenReturn(new InstagramIdentity("1", "Raúl"));
        when(promotions.brandRefs()).thenReturn(List.of(
                new BrandRef("b1", "Marca Uno"), new BrandRef("b2", "Otra"), new BrandRef("b3", "Tercera")));
        when(accounts.account("b1")).thenReturn(Optional.of(new InstagramAccount("17", "viejo")));
        when(accounts.account("b2")).thenReturn(Optional.of(new InstagramAccount("18", "otra-vieja")));
        when(accounts.account("b3")).thenReturn(Optional.of(new InstagramAccount("19", "tercera")));
        when(instagram.account(KEY, "17")).thenReturn(new InstagramAccountInfo("17", "marca"));
        when(instagram.publishingLimit(KEY, "17")).thenReturn(new InstagramQuota(3, 25));
        when(instagram.account(KEY, "18")).thenReturn(new InstagramAccountInfo("18", null));
        when(instagram.publishingLimit(KEY, "18")).thenReturn(new InstagramQuota(1, 25));
        when(instagram.account(KEY, "19")).thenReturn(new InstagramAccountInfo("19", "tercera"));
        when(instagram.publishingLimit(KEY, "19")).thenThrow(new RuntimeException("fuera de cupo"));
        service.check();

        assertThat(service.health()).isEqualTo(new InstagramConnection.Health("FAILED",
                "Clave de usuario del sistema · @marca 3/25 · Otra 1/25 · @tercera (fuera de cupo)"));
    }

    // ------------------------------------------------------------------ Asignar y leer la cuenta de una marca

    @Test
    void assignDetectedSavesTheAccountAndPublishesTheChange() {
        haveKey();

        service.assignDetected("b1", "17", "marca");

        verify(promotions).requireBrand("b1");
        verify(accounts).save("b1", new InstagramAccount("17", "marca"));
        verify(events).publishEvent(new FactoryChanged("instagram", "b1"));
        verifyArmory("WAITING", "Clave de usuario del sistema, sin comprobar todavía");
    }

    @Test
    void assignDetectedStopsForAnUnknownBrand() {
        doThrow(new IllegalArgumentException("Marca desconocida")).when(promotions).requireBrand("nope");

        assertThatThrownBy(() -> service.assignDetected("nope", "17", "marca"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Marca desconocida");
        verify(accounts, never()).save(anyString(), any());
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void refreshForgetsTheCheckAndRefreshesTheArmory() {
        haveKey();
        when(instagram.me(KEY)).thenReturn(new InstagramIdentity("1", "Raúl"));
        service.check();
        assertThat(service.hasCheck()).isTrue();
        clearInvocations(armory);

        service.refresh();

        assertThat(service.hasCheck()).isFalse();
        verifyArmory("WAITING", "Clave de usuario del sistema, sin comprobar todavía");
    }

    /** Una comprobación con Meta ya hecha: deja la última puesta. */
    private void checkedOnce() {
        haveKey();
        when(instagram.me(KEY)).thenReturn(new InstagramIdentity("1", "Raúl"));
        service.check();
        assertThat(service.hasCheck()).isTrue();
    }

    @Test
    void savingTheKeyDropsTheLastCheck() {
        checkedOnce();

        service.saveKey(KEY);

        assertThat(service.hasCheck()).isFalse();
    }

    @Test
    void removingTheKeyDropsTheLastCheck() {
        checkedOnce();

        service.deleteKey();

        assertThat(service.hasCheck()).isFalse();
    }

    @Test
    void assigningAnAccountDropsTheLastCheck() {
        checkedOnce();

        service.assignDetected("b1", "17", "marca");

        assertThat(service.hasCheck()).isFalse();
    }

    @Test
    void savingAnAccountDropsTheLastCheck() {
        checkedOnce();
        when(instagram.account(KEY, "17841400000001"))
                .thenReturn(new InstagramAccountInfo("17841400000001", "marca_meta"));

        service.saveAccount("b1", "17841400000001");

        assertThat(service.hasCheck()).isFalse();
    }

    @Test
    void accountReturnsTheStoredAccount() {
        var stored = new InstagramAccount("17", "marca");
        when(accounts.account("b1")).thenReturn(Optional.of(stored));

        assertThat(service.account("b1")).isEqualTo(Optional.of(stored));
        verify(promotions).requireBrand("b1");
    }

    @Test
    void accountIsEmptyWhenTheBrandHasNone() {
        assertThat(service.account("b1")).isEmpty();
    }

    @Test
    void accountStopsForAnUnknownBrand() {
        doThrow(new IllegalArgumentException("Marca desconocida")).when(promotions).requireBrand("nope");

        assertThatThrownBy(() -> service.account("nope"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Marca desconocida");
        verify(accounts, never()).account(anyString());
    }

    // ------------------------------------------------------------------ Guardar el identificador de una marca

    @Test
    void saveAccountWithAnEmptyIdRemovesTheAccount() {
        assertThat(service.saveAccount("b1", "   ")).isEmpty();

        verify(accounts).delete("b1");
        verify(events).publishEvent(new FactoryChanged("instagram", "b1"));
        verifyNoInteractions(instagram);
    }

    @Test
    void saveAccountRefusesIdsThatAreNotBetweenFiveAndThirtyDigits() {
        for (String id : List.of("1234", "12a456", "1234567890123456789012345678901")) {
            assertThatThrownBy(() -> service.saveAccount("b1", id))
                    .as("id %s", id)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("El identificador de la cuenta de Instagram es un número largo (solo cifras)");
        }
        verifyNoInteractions(instagram);
        verify(accounts, never()).save(anyString(), any());
    }

    @Test
    void saveAccountAcceptsFiveAndThirtyDigitIds() {
        haveKey();
        when(instagram.account(KEY, "12345")).thenReturn(new InstagramAccountInfo("12345", "cinco"));
        when(instagram.account(KEY, "123456789012345678901234567890")).thenReturn(new InstagramAccountInfo(
                "123456789012345678901234567890", "treinta"));

        assertThat(service.saveAccount("b1", "12345")).contains(new InstagramAccount("12345", "cinco"));
        assertThat(service.saveAccount("b1", "123456789012345678901234567890"))
                .contains(new InstagramAccount("123456789012345678901234567890", "treinta"));
    }

    @Test
    void saveAccountNeedsAKeyFirst() {
        assertThatThrownBy(() -> service.saveAccount("b1", "17841400000001"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Primero conecta con Instagram o pega la clave de Meta en «Agentes y herramientas» › Instagram · API oficial");
        verifyNoInteractions(instagram);
        verify(accounts, never()).save(anyString(), any());
    }

    @Test
    void saveAccountAsksMetaAndStoresTheUsernameMetaSays() {
        haveKey();
        when(instagram.account(KEY, "17841400000001"))
                .thenReturn(new InstagramAccountInfo("17841400000001", "marca_meta"));

        var saved = service.saveAccount("b1", "  17841400000001 ");

        assertThat(saved).contains(new InstagramAccount("17841400000001", "marca_meta"));
        verify(accounts).save("b1", new InstagramAccount("17841400000001", "marca_meta"));
        verify(events).publishEvent(new FactoryChanged("instagram", "b1"));
        verifyArmory("WAITING", "Clave de usuario del sistema, sin comprobar todavía");
    }

    @Test
    void saveAccountReportsAMetaRefusalWithoutSaving() {
        haveKey();
        when(instagram.account(KEY, "17841400000001"))
                .thenThrow(new InstagramException(InstagramException.Kind.REJECTED, "id no existe"));

        assertThatThrownBy(() -> service.saveAccount("b1", "17841400000001"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No se ha guardado: id no existe");
        verify(accounts, never()).save(anyString(), any());
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void saveAccountStopsForAnUnknownBrandEvenWhenMetaWouldAcceptTheId() {
        haveKey();
        when(instagram.account(KEY, "17841400000001"))
                .thenReturn(new InstagramAccountInfo("17841400000001", "marca_meta"));
        doThrow(new IllegalArgumentException("Marca desconocida")).when(promotions).requireBrand("nope");

        assertThatThrownBy(() -> service.saveAccount("nope", "17841400000001"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Marca desconocida");
        verify(instagram, never()).account(anyString(), anyString());
        verify(accounts, never()).save(anyString(), any());
        verify(accounts, never()).delete(anyString());
    }
}
