package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.socialhub.promotion.PromotionQueries;
import com.socialhub.promotion.PromotionQueries.BrandRef;
import com.socialhub.publishing.InstagramOAuth;
import com.socialhub.publishing.domain.InstagramAccount;
import com.socialhub.publishing.domain.InstagramAccountRepository;
import com.socialhub.publishing.domain.InstagramException;
import com.socialhub.publishing.domain.InstagramGateway;
import com.socialhub.publishing.domain.InstagramIdentity;
import com.socialhub.publishing.domain.MetaOAuthGateway;
import com.socialhub.publishing.domain.MetaPageAccount;
import com.socialhub.publishing.domain.MetaToken;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * «Conectar con Instagram» sin Spring: el inicio de sesión de Meta (estados de un solo uso y caducidad), la vuelta, la
 * asignación automática de cuentas, la renovación de la clave y el aviso de caducidad. Meta, las credenciales y los
 * repositorios se simulan con Mockito; el reloj es uno que se puede mover para probar la caducidad.
 */
class InstagramOAuthServiceTest {

    static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    static final String APP_ID = "123456789012";
    static final String SECRET = "abcdefghijklmnop1234";
    static final String REDIRECT = "http://localhost:8686/api/instagram/oauth/callback";
    static final String AUTH_URL = "https://www.facebook.com/dialog/oauth?x=1";

    /** Reloj que se mueve a mano: la caducidad de los estados se prueba avanzándolo. */
    static final class MovableClock extends Clock {
        Instant now;

        MovableClock(Instant now) { this.now = now; }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    MovableClock clock = new MovableClock(NOW);
    InstagramCredentials credentials = mock(InstagramCredentials.class);
    MetaOAuthGateway oauth = mock(MetaOAuthGateway.class);
    InstagramGateway instagram = mock(InstagramGateway.class);
    InstagramAccountRepository accounts = mock(InstagramAccountRepository.class);
    InstagramService instagramService = mock(InstagramService.class);
    PromotionQueries promotions = mock(PromotionQueries.class);
    InstagramOAuthService service;

    @BeforeEach
    void setUp() {
        when(credentials.appId()).thenReturn(Optional.of(APP_ID));
        when(credentials.appSecret()).thenReturn(Optional.of(SECRET));
        when(oauth.authorizationUrl(anyString(), anyString(), anyString(), anyList())).thenReturn(AUTH_URL);
        service = new InstagramOAuthService(credentials, oauth, instagram, accounts, instagramService, promotions, clock, 8686);
    }

    // ------------------------------------------------------------------ Ayudas

    /** Empieza el inicio de sesión y devuelve el {@code state} que el servicio mandó a Meta. */
    private String startState() {
        service.start();
        ArgumentCaptor<String> state = ArgumentCaptor.forClass(String.class);
        verify(oauth, atLeast(1)).authorizationUrl(eq(APP_ID), eq(REDIRECT), state.capture(), eq(InstagramOAuthService.SCOPES));
        return state.getValue();
    }

    /** Un inicio de sesión que Meta completa con una clave de 60 días (o la duración que se pida) y las páginas dadas. */
    private void stubLogin(Long expiresInSeconds, List<MetaPageAccount> pages) {
        when(oauth.exchangeCode(APP_ID, SECRET, REDIRECT, "CODE")).thenReturn(new MetaToken("short", null));
        when(oauth.toLongLived(APP_ID, SECRET, "short")).thenReturn(new MetaToken("long", expiresInSeconds));
        when(oauth.pages("long")).thenReturn(pages);
        when(instagram.me("long")).thenReturn(new InstagramIdentity("1", "Raúl"));
    }

    private static MetaPageAccount page(String pageName, String igUserId, String username) {
        return new MetaPageAccount(pageName, igUserId, username);
    }

    private static InstagramCredentials.Connection connection(String token, Instant expiresAt, String name, List<String> usernames) {
        return new InstagramCredentials.Connection(token, expiresAt, name, usernames);
    }

    // ------------------------------------------------------------------ Estado de la conexión

    @Test
    void redirectUriUsesTheConfiguredPort() {
        assertThat(service.redirectUri()).isEqualTo(REDIRECT);
    }

    @Test
    void overviewReportsTheOAuthConnectionFirst() {
        var conn = connection("t", NOW.plus(Duration.ofDays(30)), "Raúl", List.of("marca"));
        when(credentials.validConnection()).thenReturn(Optional.of(conn));
        when(credentials.connection()).thenReturn(Optional.of(conn));
        when(credentials.systemKey()).thenReturn(Optional.of("sistema"));

        InstagramOAuth.Overview o = service.overview();

        assertThat(o.source()).isEqualTo("OAUTH");
        assertThat(o.systemKey()).isTrue();
        assertThat(o.app()).isEqualTo(new InstagramOAuth.App(APP_ID, true, REDIRECT));
        assertThat(o.connection()).isEqualTo(new InstagramOAuth.ConnectionInfo("Raúl", List.of("marca"), NOW.plus(Duration.ofDays(30)), 30, false));
    }

    @Test
    void overviewFallsBackToTheSystemKeyAndThenToNone() {
        when(credentials.systemKey()).thenReturn(Optional.of("sistema"));
        assertThat(service.overview().source()).isEqualTo("SYSTEM_USER");

        when(credentials.systemKey()).thenReturn(Optional.empty());
        InstagramOAuth.Overview none = service.overview();
        assertThat(none.source()).isEqualTo("NONE");
        assertThat(none.connection()).isNull();
    }

    // ------------------------------------------------------------------ App ID y App Secret

    @Test
    void saveAppRefusesAnIdThatIsNotOnlyDigitsOrIsTooShort() {
        assertThatThrownBy(() -> service.saveApp("1234", SECRET))
                .isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith("El App ID es un número");
        assertThatThrownBy(() -> service.saveApp("12a456789", SECRET))
                .isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith("El App ID es un número");
        verifyNoInteractions(oauth);
    }

    @Test
    void saveAppRefusesASecretWithSymbolsOrShorterThanSixteenCharacters() {
        assertThatThrownBy(() -> service.saveApp(APP_ID, "abc"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith("El App Secret tiene que ser letras y números");
        assertThatThrownBy(() -> service.saveApp(APP_ID, "abcdefghijklmno"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith("El App Secret tiene que ser letras y números");
        assertThatThrownBy(() -> service.saveApp(APP_ID, "abcdefghijklmnop-12"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith("El App Secret tiene que ser letras y números");
        verifyNoInteractions(oauth);
    }

    @Test
    void saveAppKeepsTheStoredSecretWhenNoneIsGiven() {
        service.saveApp(APP_ID, null);
        service.saveApp(APP_ID, "   ");

        verify(oauth, times(2)).verifyApp(APP_ID, SECRET);
        verify(credentials, times(2)).saveApp(APP_ID, null);
        verify(instagramService, times(2)).refresh();
    }

    @Test
    void saveAppNeedsASecretSomewhere() {
        when(credentials.appSecret()).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.saveApp(APP_ID, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Falta el App Secret");
        verify(oauth, never()).verifyApp(anyString(), anyString());
    }

    @Test
    void saveAppTrimsTheValuesBeforeCheckingAndSavingThem() {
        service.saveApp("  " + APP_ID + " ", " " + SECRET + " ");

        verify(oauth).verifyApp(APP_ID, SECRET);
        verify(credentials).saveApp(APP_ID, SECRET);
        verify(instagramService).refresh();
    }

    @Test
    void saveAppRefusesWhenMetaRejectsTheKeysAndSavesNothing() {
        org.mockito.Mockito.doThrow(new InstagramException(InstagramException.Kind.REJECTED, "clave inválida"))
                .when(oauth).verifyApp(APP_ID, SECRET);

        assertThatThrownBy(() -> service.saveApp(APP_ID, SECRET))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("No se ha guardado: clave inválida");
        verify(credentials, never()).saveApp(anyString(), any());
        verify(instagramService, never()).refresh();
    }

    // ------------------------------------------------------------------ Empezar

    @Test
    void startNeedsTheAppIdAndTheSecret() {
        when(credentials.appId()).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.start()).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Primero guarda el App ID y el App Secret de tu app de Meta");

        when(credentials.appId()).thenReturn(Optional.of(APP_ID));
        when(credentials.appSecret()).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.start()).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Primero guarda el App ID y el App Secret de tu app de Meta");
        verifyNoInteractions(oauth);
    }

    @Test
    void startSendsTheUserToMetaWithAFreshStateEachTime() {
        ArgumentCaptor<String> first = ArgumentCaptor.forClass(String.class);
        assertThat(service.start()).isEqualTo(AUTH_URL);
        verify(oauth).authorizationUrl(eq(APP_ID), eq(REDIRECT), first.capture(), eq(InstagramOAuthService.SCOPES));
        String s1 = first.getValue();
        String s2 = startState();

        assertThat(s1).hasSize(43);
        assertThat(s2).isNotEqualTo(s1).hasSize(43);
    }

    @Test
    void aStateStartedEarlierStaysValidWhenAnotherStartIsMade() {
        String earlier = startState();
        clock.now = NOW.plus(Duration.ofMinutes(1));
        startState();
        stubLogin(null, List.of());

        assertThat(service.callback("CODE", earlier, null, null).ok()).isTrue();
    }

    @Test
    void twentyOpenStatesAreAllKept() {
        List<String> states = new ArrayList<>();
        for (int i = 0; i < 20; i++) states.add(startState());
        stubLogin(null, List.of());

        assertThat(service.callback("CODE", states.get(0), null, null).ok()).as("con veinte abiertos, el primero sigue valido").isTrue();
    }

    @Test
    void theTwentyFirstStartClearsTheOpenStates() {
        List<String> states = new ArrayList<>();
        for (int i = 0; i < 21; i++) states.add(startState());
        stubLogin(null, List.of());

        assertThat(service.callback("CODE", states.get(0), null, null).ok()).as("el vigesimoprimero limpia los anteriores").isFalse();
        assertThat(service.callback("CODE", states.get(20), null, null).ok()).as("el último sigue valido").isTrue();
    }

    @Test
    void expiredStatesAreForgottenSoTheyDoNotCountTowardsTheLimit() {
        for (int i = 0; i < 19; i++) startState();
        clock.now = NOW.plus(Duration.ofMinutes(11));
        String fresh = startState();
        for (int i = 0; i < 19; i++) startState();
        stubLogin(null, List.of());

        assertThat(service.callback("CODE", fresh, null, null).ok())
                .as("los diecinueve caducados se olvidan: veinte abiertos no limpian el estado fresco")
                .isTrue();
    }

    // ------------------------------------------------------------------ La vuelta de Meta

    @Test
    void aStateIsOneUseOnly() {
        String state = startState();
        stubLogin(null, List.of());

        assertThat(service.callback("CODE", state, null, null).ok()).isTrue();
        InstagramOAuth.CallbackResult again = service.callback("CODE", state, null, null);

        assertThat(again.ok()).isFalse();
        assertThat(again.message()).startsWith("La respuesta de Meta no es de una conexión que hayas empezado aquí");
        verify(oauth, times(1)).exchangeCode(APP_ID, SECRET, REDIRECT, "CODE");
    }

    @Test
    void anUnknownOrMissingStateIsRejectedWithoutCallingMeta() {
        InstagramOAuth.CallbackResult unknown = service.callback("CODE", "desconocido", null, null);
        InstagramOAuth.CallbackResult missing = service.callback("CODE", null, null, null);

        assertThat(unknown.ok()).isFalse();
        assertThat(unknown.message()).startsWith("La respuesta de Meta no es de una conexión que hayas empezado aquí");
        assertThat(missing.ok()).isFalse();
        assertThat(missing.message()).isEqualTo(unknown.message());
        verifyNoInteractions(oauth);
    }

    @Test
    void aStateOlderThanTenMinutesIsRejectedButExactlyTenIsFine() {
        String tenMinutes = startState();
        clock.now = NOW.plus(Duration.ofMinutes(10));
        stubLogin(null, List.of());
        assertThat(service.callback("CODE", tenMinutes, null, null).ok()).as("justo a los diez minutos").isTrue();

        String older = startState();
        clock.now = clock.now.plusSeconds(601);
        assertThat(service.callback("CODE", older, null, null).ok()).as("pasados diez minutos").isFalse();
        verify(oauth, times(1)).exchangeCode(APP_ID, SECRET, REDIRECT, "CODE");
    }

    @Test
    void anAccessDeniedErrorIsSaidPlainlyAndSpendsTheState() {
        String state = startState();

        InstagramOAuth.CallbackResult r = service.callback(null, state, "access_denied", "el usuario cancela");

        assertThat(r.ok()).isFalse();
        assertThat(r.message()).isEqualTo("No has dado el permiso en Meta, así que no se ha conectado nada.");
        assertThat(service.callback("CODE", state, null, null).ok()).as("el estado se gasta aunque Meta dé error").isFalse();
        verify(oauth, never()).exchangeCode(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void anyOtherMetaErrorIsNamed() {
        String state = startState();

        InstagramOAuth.CallbackResult r = service.callback(null, state, "server_error", null);

        assertThat(r.ok()).isFalse();
        assertThat(r.message()).isEqualTo("Meta no ha completado la conexión (server_error). Inténtalo de nuevo.");
    }

    @Test
    void aMissingCodeIsRefusedBeforeCallingMeta() {
        String state = startState();

        assertThat(service.callback(null, state, null, null).message())
                .isEqualTo("Meta no devolvió el código de autorización. Inténtalo de nuevo.");
        assertThat(service.callback(" ", startState(), null, null).message())
                .isEqualTo("Meta no devolvió el código de autorización. Inténtalo de nuevo.");
        verify(oauth, never()).exchangeCode(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void aMissingAppIdOrSecretIsRefusedBeforeCallingMeta() {
        String state = startState();
        String again = startState();

        when(credentials.appId()).thenReturn(Optional.empty());
        assertThat(service.callback("CODE", state, null, null).message())
                .isEqualTo("Falta el App ID o el App Secret: guárdalos y vuelve a conectar.");

        when(credentials.appId()).thenReturn(Optional.of(APP_ID));
        when(credentials.appSecret()).thenReturn(Optional.empty());
        assertThat(service.callback("CODE", again, null, null).message())
                .isEqualTo("Falta el App ID o el App Secret: guárdalos y vuelve a conectar.");
        verify(oauth, never()).exchangeCode(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void aSuccessfulLoginSavesTheLongLivedKeyTheAccountsAndAssignsThem() {
        String state = startState();
        stubLogin(5_184_000L, List.of(page("Página", "17", "marca")));
        when(promotions.brandRefs()).thenReturn(List.of(new BrandRef("b1", "Marca Uno")));
        when(promotions.handleOf("b1")).thenReturn("@marca");

        InstagramOAuth.CallbackResult r = service.callback("CODE", state, null, null);

        assertThat(r.ok()).isTrue();
        assertThat(r.message()).isEqualTo("Conectado con Meta. Cuentas encontradas: @marca. Asignadas solas: Marca Uno → @marca.");
        verify(credentials).saveConnection(connection("long", NOW.plusSeconds(5_184_000), "Raúl", List.of("marca")));
        verify(instagramService).assignDetected("b1", "17", "marca");
        verify(instagramService).refresh();
    }

    @Test
    void aLongLivedKeyWithoutLifetimeLastsSixtyDays() {
        String state = startState();
        stubLogin(null, List.of(page("Página", "17", "marca")));

        service.callback("CODE", state, null, null);

        verify(credentials).saveConnection(connection("long", NOW.plus(Duration.ofDays(60)), "Raúl", List.of("marca")));
    }

    @Test
    void theLoginStillWorksWhenTheNameCannotBeRead() {
        String state = startState();
        stubLogin(null, List.of(page("Página", "17", "marca")));
        when(instagram.me("long")).thenThrow(new InstagramException(InstagramException.Kind.UNCERTAIN, "sin respuesta"));

        InstagramOAuth.CallbackResult r = service.callback("CODE", state, null, null);

        assertThat(r.ok()).isTrue();
        verify(credentials).saveConnection(connection("long", NOW.plus(Duration.ofDays(60)), null, List.of("marca")));
    }

    @Test
    void aMetaErrorDuringTheExchangeIsReturnedAndNothingIsSaved() {
        String state = startState();
        when(oauth.exchangeCode(APP_ID, SECRET, REDIRECT, "CODE"))
                .thenThrow(new InstagramException(InstagramException.Kind.REJECTED, "código caducado"));

        InstagramOAuth.CallbackResult r = service.callback("CODE", state, null, null);

        assertThat(r.ok()).isFalse();
        assertThat(r.message()).isEqualTo("código caducado");
        verify(credentials, never()).saveConnection(any());
        verify(instagramService, never()).refresh();
    }

    @Test
    void whenNoInstagramAccountIsFoundTheUserIsToldWhatToDo() {
        String state = startState();
        stubLogin(null, List.of(page("Página", null, null)));

        InstagramOAuth.CallbackResult r = service.callback("CODE", state, null, null);

        assertThat(r.ok()).isTrue();
        assertThat(r.message()).isEqualTo("Conectado, pero Meta no encontró ninguna cuenta de Instagram profesional vinculada a "
                + "tus páginas de Facebook. Vincula la cuenta a una página y vuelve a conectar, o pon el identificador a mano "
                + "en la ficha de la marca.");
    }

    @Test
    void whenAccountsAreFoundButNoBrandTakesThemTheUserAssignsThemByHand() {
        String state = startState();
        stubLogin(null, List.of(page("Página", "17", "marca"), page("Otra", "18", "otra")));

        InstagramOAuth.CallbackResult r = service.callback("CODE", state, null, null);

        assertThat(r.message()).isEqualTo("Conectado con Meta. Cuentas encontradas: @marca, @otra. Asigna cada una a su marca en la ficha.");
    }

    // ------------------------------------------------------------------ Asignación automática

    @Test
    void autoAssignSkipsBrandsWithoutHandleAndWithoutAMatchingAccount() {
        String state = startState();
        stubLogin(null, List.of(page("Página", "17", "marca")));
        when(promotions.brandRefs()).thenReturn(List.of(new BrandRef("b1", "Sin usuario"), new BrandRef("b2", "Otra")));
        when(promotions.handleOf("b2")).thenReturn("@nadie");

        service.callback("CODE", state, null, null);

        verify(instagramService, never()).assignDetected(anyString(), anyString(), anyString());
    }

    @Test
    void autoAssignDoesNotOverwriteAnAccountSetByHandWithAnotherId() {
        String state = startState();
        stubLogin(null, List.of(page("Página", "17", "marca")));
        when(promotions.brandRefs()).thenReturn(List.of(new BrandRef("b1", "Marca Uno")));
        when(promotions.handleOf("b1")).thenReturn("@marca");
        when(accounts.account("b1")).thenReturn(Optional.of(new InstagramAccount("99", "otra")));

        InstagramOAuth.CallbackResult r = service.callback("CODE", state, null, null);

        verify(instagramService, never()).assignDetected(anyString(), anyString(), anyString());
        assertThat(r.message()).endsWith("Asigna cada una a su marca en la ficha.");
    }

    @Test
    void autoAssignReassignsTheSameAccountAgain() {
        String state = startState();
        stubLogin(null, List.of(page("Página", "17", "marca")));
        when(promotions.brandRefs()).thenReturn(List.of(new BrandRef("b1", "Marca Uno")));
        when(promotions.handleOf("b1")).thenReturn("@marca");
        when(accounts.account("b1")).thenReturn(Optional.of(new InstagramAccount("17", "marca")));

        service.callback("CODE", state, null, null);

        verify(instagramService).assignDetected("b1", "17", "marca");
    }

    @Test
    void normalizeIgnoresCaseSpacesAndTheAtSign() {
        assertThat(InstagramOAuthService.normalize(null)).isEmpty();
        assertThat(InstagramOAuthService.normalize("  @MarcaUno ")).isEqualTo("marcauno");
        assertThat(InstagramOAuthService.normalize("marcauno")).isEqualTo("marcauno");
    }

    // ------------------------------------------------------------------ Cuentas detectadas

    @Test
    void detectedNeedsAConnectionFirst() {
        when(credentials.activeToken()).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.detected()).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Primero conecta con Instagram o pega la clave de usuario del sistema");
    }

    @Test
    void detectedListsOnlyPagesWithInstagramAndTheBrandOfEachOne() {
        when(credentials.activeToken()).thenReturn(Optional.of("key"));
        when(oauth.pages("key")).thenReturn(List.of(page("Página", "17", "marca"), page("Sin cuenta", null, null),
                page("Página2", "18", "otra")));
        when(promotions.brandRefs()).thenReturn(List.of(new BrandRef("b1", "Marca Uno")));
        when(accounts.account("b1")).thenReturn(Optional.of(new InstagramAccount("17", "marca")));

        assertThat(service.detected()).containsExactly(
                new InstagramOAuth.Detected("17", "marca", "Página", "b1"),
                new InstagramOAuth.Detected("18", "otra", "Página2", null));
    }

    @Test
    void detectedReportsAMetaFailureAsAnArgumentError() {
        when(credentials.activeToken()).thenReturn(Optional.of("key"));
        when(oauth.pages("key")).thenThrow(new InstagramException(InstagramException.Kind.UNCERTAIN, "Meta no responde"));

        assertThatThrownBy(() -> service.detected()).isInstanceOf(IllegalArgumentException.class).hasMessage("Meta no responde");
    }

    // ------------------------------------------------------------------ Renovar

    @Test
    void renewNeedsTheAppIdAndTheSecret() {
        when(credentials.appId()).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.renew()).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Primero guarda el App ID y el App Secret de tu app de Meta");

        when(credentials.appId()).thenReturn(Optional.of(APP_ID));
        when(credentials.appSecret()).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.renew()).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Primero guarda el App ID y el App Secret de tu app de Meta");
    }

    @Test
    void renewWithoutAValidConnectionSendsTheUserBackToMeta() {
        InstagramOAuth.Renewal r = service.renew();

        assertThat(r.renewed()).isFalse();
        assertThat(r.message()).isEqualTo("La conexión ya caducó (o no existe): te llevo a Meta para darla de nuevo.");
        assertThat(r.authorizationUrl()).isEqualTo(AUTH_URL);
    }

    @Test
    void renewIsRefusedWhenMetaDoesNotAnswerAndKeepsTheConnection() {
        when(credentials.validConnection()).thenReturn(Optional.of(connection("old", NOW.plus(Duration.ofDays(1)), "Raúl", List.of("viejo"))));
        when(oauth.toLongLived(APP_ID, SECRET, "old")).thenThrow(new InstagramException(InstagramException.Kind.UNCERTAIN, "timeout"));

        assertThatThrownBy(() -> service.renew()).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No se ha podido renovar (Meta no responde): timeout. La conexión sigue como estaba.");
        verify(credentials, never()).saveConnection(any());
    }

    @Test
    void renewSendsTheUserBackToMetaWhenTheKeyIsRejected() {
        when(credentials.validConnection()).thenReturn(Optional.of(connection("old", NOW.plus(Duration.ofDays(1)), "Raúl", List.of("viejo"))));
        when(oauth.toLongLived(APP_ID, SECRET, "old")).thenThrow(new InstagramException(InstagramException.Kind.REJECTED, "caducada"));

        InstagramOAuth.Renewal r = service.renew();

        assertThat(r.renewed()).isFalse();
        assertThat(r.message()).isEqualTo("Meta no acepta renovar la clave (caducada): te llevo a Meta para darla de nuevo.");
        assertThat(r.authorizationUrl()).isEqualTo(AUTH_URL);
    }

    @Test
    void renewExtendsTheKeyAndRereadsTheAccounts() {
        when(credentials.validConnection()).thenReturn(Optional.of(connection("old", NOW.plus(Duration.ofDays(1)), "Raúl", List.of("viejo"))));
        when(oauth.toLongLived(APP_ID, SECRET, "old")).thenReturn(new MetaToken("new", 864_000L));
        when(oauth.pages("new")).thenReturn(List.of(page("Página", "17", "marca")));

        InstagramOAuth.Renewal r = service.renew();

        verify(credentials).saveConnection(connection("new", NOW.plus(Duration.ofDays(10)), "Raúl", List.of("marca")));
        verify(instagramService).refresh();
        assertThat(r.renewed()).isTrue();
        assertThat(r.message()).isEqualTo("Conexión renovada: dura otros 10 días.");
        assertThat(r.authorizationUrl()).isNull();
    }

    @Test
    void renewKeepsTheAccountsWhenTheyCannotBeReread() {
        when(credentials.validConnection()).thenReturn(Optional.of(connection("old", NOW.plus(Duration.ofDays(1)), "Raúl", List.of("viejo"))));
        when(oauth.toLongLived(APP_ID, SECRET, "old")).thenReturn(new MetaToken("new", 864_000L));
        when(oauth.pages("new")).thenThrow(new InstagramException(InstagramException.Kind.UNCERTAIN, "sin respuesta"));

        InstagramOAuth.Renewal r = service.renew();

        verify(credentials).saveConnection(connection("new", NOW.plus(Duration.ofDays(10)), "Raúl", List.of("viejo")));
        assertThat(r.renewed()).isTrue();
    }

    @Test
    void aRenewedKeyWithoutLifetimeLastsSixtyDays() {
        when(credentials.validConnection()).thenReturn(Optional.of(connection("old", NOW.plus(Duration.ofDays(1)), "Raúl", List.of("viejo"))));
        when(oauth.toLongLived(APP_ID, SECRET, "old")).thenReturn(new MetaToken("new", null));
        when(oauth.pages("new")).thenReturn(List.of());

        InstagramOAuth.Renewal r = service.renew();

        verify(credentials).saveConnection(connection("new", NOW.plus(Duration.ofDays(60)), "Raúl", List.of("viejo")));
        assertThat(r.message()).isEqualTo("Conexión renovada: dura otros 60 días.");
    }

    // ------------------------------------------------------------------ Desconectar y avisar

    @Test
    void disconnectRemovesTheConnectionAndRefreshes() {
        service.disconnect();

        verify(credentials).deleteConnection();
        verify(instagramService).refresh();
    }

    @Test
    void noticeWarnsWhenTheConnectionIsExpiredOrExpiresWithinTenDays() {
        when(credentials.systemKey()).thenReturn(Optional.of("sistema"));

        when(credentials.connection()).thenReturn(Optional.of(connection("t", NOW.minusSeconds(1), "Raúl", List.of())));
        assertThat(service.notice()).contains(new InstagramOAuth.Notice(true, 0, true));

        when(credentials.connection()).thenReturn(Optional.of(connection("t", NOW.plus(Duration.ofDays(10)), "Raúl", List.of())));
        assertThat(service.notice()).contains(new InstagramOAuth.Notice(false, 10, true));
    }

    @Test
    void noticeStaysSilentWhileTheConnectionLastsMoreThanTenDays() {
        when(credentials.connection()).thenReturn(Optional.of(connection("t", NOW.plus(Duration.ofDays(11)), "Raúl", List.of())));
        assertThat(service.notice()).isEmpty();

        when(credentials.connection()).thenReturn(Optional.empty());
        assertThat(service.notice()).isEmpty();
    }
}
