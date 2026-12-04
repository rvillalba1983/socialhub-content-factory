package com.socialhub.publishing.adapter.out.instagram;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.socialhub.publishing.adapter.out.LocalHttpServer;
import com.socialhub.publishing.adapter.out.LocalHttpServer.Reply;
import com.socialhub.publishing.adapter.out.LocalHttpServer.Request;
import com.socialhub.publishing.adapter.out.RecordedCalls;
import com.socialhub.publishing.domain.InstagramException;
import com.socialhub.publishing.domain.InstagramException.Kind;
import com.socialhub.publishing.domain.MetaPageAccount;
import com.socialhub.publishing.domain.MetaToken;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Lo que {@link HttpMetaOAuthGateway} pide a Meta durante el inicio de sesión y cómo entiende lo que contesta, contra un
 * servidor local. Los errores se clasifican por el texto de Meta, y ninguno cuenta como «clave no válida».
 */
class HttpMetaOAuthGatewayTest {

    private static final String SECRET = "Meta no acepta el App Secret: cópialo de nuevo en tu app › Configuración › Básica";
    private static final String REDIRECT = "la dirección de redireccionamiento no coincide con la de tu app en Meta: copia la de "
            + "SocialHub en «URI de redireccionamiento OAuth válidas»";
    private static final String APP = "Meta no reconoce el App ID o la app no está disponible: revísalo en tu app › Configuración › Básica";
    private static final String CODE = "Meta no acepta el código de autorización (ya se usó o ha caducado): vuelve a pulsar «Conectar con Instagram»";
    private static final String REVOKED = "Meta no acepta la clave: está caducada o revocada";
    private static final String UNKNOWN = "Meta respondió con un error (código 0): el detalle está en «Operaciones externas»";
    private static final Map<String, String> MESSAGES =
            Map.of("SECRET", SECRET, "REDIRECT", REDIRECT, "APP", APP, "CODE", CODE, "REVOKED", REVOKED, "UNKNOWN", UNKNOWN);

    final LocalHttpServer meta = new LocalHttpServer();
    final RecordedCalls recorded = new RecordedCalls();
    final HttpMetaOAuthGateway gateway = new HttpMetaOAuthGateway(meta.url() + "/", "https://dialogo.test/", "v23.0", recorded.external());

    @AfterEach
    void stop() {
        Thread.interrupted(); // si una prueba deja el hilo interrumpido, que no pase a la siguiente
        meta.close();
    }

    private static InstagramException failure(Runnable call) {
        return catchThrowableOfType(InstagramException.class, call::run);
    }

    private static void assertFailure(Runnable call, Kind kind, String message) {
        InstagramException e = failure(call);
        assertThat(e).as("falla con InstagramException").isNotNull();
        assertThat(e.kind()).isEqualTo(kind);
        assertThat(e.getMessage()).isEqualTo(message);
    }

    @Test
    void theAuthorizationAddressPointsToTheDialogWithoutCallingAnyone() {
        assertThat(gateway.authorizationUrl("123", "http://localhost:8686/vuelta", "a b", List.of("uno", "dos")))
                .isEqualTo("https://dialogo.test/v23.0/dialog/oauth?client_id=123&redirect_uri=http%3A%2F%2Flocalhost%3A8686%2Fvuelta"
                        + "&state=a+b&response_type=code&scope=uno%2Cdos");
        assertThat(meta.requests()).isEmpty();
        assertThat(recorded.calls()).isEmpty();
    }

    @Test
    void verifyingTheAppSendsTheSecretInTheBodyOfAPost() {
        gateway.verifyApp("123", "se creto");
        Request request = meta.only();
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.path()).isEqualTo("/v23.0/oauth/access_token");
        assertThat(request.query()).isNull();
        assertThat(request.header("Authorization")).isNull();
        assertThat(request.header("Accept")).isEqualTo("application/json");
        assertThat(request.header("Content-Type")).isEqualTo("application/x-www-form-urlencoded");
        assertThat(request.form()).containsExactlyInAnyOrderEntriesOf(
                Map.of("grant_type", "client_credentials", "client_id", "123", "client_secret", "se creto"));
        assertThat(recorded.calls()).containsExactly("Instagram | oauth_verify_app | null");
    }

    @Test
    void exchangesTheCodeForAKeyAndItsDuration() {
        meta.answer(Reply.ok("{\"access_token\":\"corta\",\"expires_in\":3600}"));
        assertThat(gateway.exchangeCode("123", "s", "http://vuelta", "c0d")).isEqualTo(new MetaToken("corta", 3600L));
        assertThat(meta.only().form()).containsExactlyInAnyOrderEntriesOf(
                Map.of("client_id", "123", "client_secret", "s", "redirect_uri", "http://vuelta", "code", "c0d"));
        assertThat(recorded.calls()).containsExactly("Instagram | oauth_code | null");
    }

    @Test
    void exchangesAShortKeyForALongOne() {
        meta.answer(Reply.ok("{\"access_token\":\"larga\",\"expires_in\":\"3600\"}"));
        assertThat(gateway.toLongLived("123", "s", "corta")).isEqualTo(new MetaToken("larga", null));
        assertThat(meta.only().form()).containsExactlyInAnyOrderEntriesOf(
                Map.of("grant_type", "fb_exchange_token", "client_id", "123", "client_secret", "s", "fb_exchange_token", "corta"));
        assertThat(recorded.calls()).containsExactly("Instagram | oauth_long_lived | null");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"access_token\":\"\"}", "no es JSON"})
    void anAnswerWithoutKeyIsRejected(String body) {
        meta.answer(Reply.ok(body));
        assertFailure(() -> gateway.exchangeCode("1", "s", "r", "c"), Kind.REJECTED, "Meta no devolvió la clave");
        assertFailure(() -> gateway.toLongLived("1", "s", "c"), Kind.REJECTED, "Meta no devolvió la clave");
    }

    @Test
    void readsThePagesWithTheirInstagramAccounts() {
        meta.answer(Reply.ok("{\"data\":[{\"name\":\"Litoques\",\"instagram_business_account\":{\"id\":\"7\",\"username\":\"litoques\"}},"
                + "{\"name\":\" \"},{}]}"));
        assertThat(gateway.pages("CLAVE")).containsExactly(new MetaPageAccount("Litoques", "7", "litoques"),
                new MetaPageAccount("(sin nombre)", null, null), new MetaPageAccount("(sin nombre)", null, null));
        Request request = meta.only();
        assertThat(request.method()).isEqualTo("GET");
        assertThat(request.path()).isEqualTo("/v23.0/me/accounts");
        assertThat(request.query()).isEqualTo("locale=es_ES&fields=name%2Cinstagram_business_account%7Bid%2Cusername%7D&limit=100");
        assertThat(request.header("Authorization")).isEqualTo("OAuth CLAVE");
        assertThat(request.header("Accept")).isEqualTo("application/json");
        assertThat(recorded.calls()).containsExactly("Instagram | me_accounts | null");
    }

    @Test
    void followsTheCursorWhileThereIsANextPage() {
        meta.answer(request -> request.params().containsKey("after")
                ? Reply.ok("{\"data\":[{\"name\":\"B\"}],\"paging\":{\"cursors\":{\"after\":\"fin\"}}}")
                : Reply.ok("{\"data\":[{\"name\":\"A\"}],\"paging\":{\"cursors\":{\"after\":\"c 1\"},\"next\":\"https://x\"}}"));
        assertThat(gateway.pages("k")).extracting(MetaPageAccount::pageName).containsExactly("A", "B");
        assertThat(meta.requests()).hasSize(2);
        assertThat(meta.requests().get(1).params()).containsEntry("after", "c 1");
    }

    @Test
    void aNextPageWithoutCursorEndsTheList() {
        meta.answer(Reply.ok("{\"data\":[{\"name\":\"A\"}],\"paging\":{\"next\":\"https://x\"}}"));
        assertThat(gateway.pages("k")).hasSize(1);
        assertThat(meta.requests()).hasSize(1);
    }

    @Test
    void neverAsksForMoreThanTenPages() {
        meta.answer(Reply.ok("{\"data\":[{\"name\":\"A\"}],\"paging\":{\"cursors\":{\"after\":\"c\"},\"next\":\"https://x\"}}"));
        assertThat(gateway.pages("k")).hasSize(10);
        assertThat(meta.requests()).hasSize(10);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            400 | {"error":{"message":"Error validating client secret."}}                       | REJECTED  | SECRET
            400 | {"error":{"message":"CLIENT SECRET wrong for application","code":101}}        | REJECTED  | SECRET
            400 | {"error":{"message":"Invalid redirect_uri for this application"}}             | REJECTED  | REDIRECT
            400 | {"error":{"message":"The Redirect URI is not allowed","code":101}}            | REJECTED  | REDIRECT
            400 | {"error":{"message":"authorization code","code":101}}                         | REJECTED  | APP
            400 | {"error":{"message":"Invalid App ID"}}                                        | REJECTED  | APP
            400 | {"error":{"message":"Error validating application."}}                         | REJECTED  | APP
            400 | {"error":{"message":"This authorization code has been used.","code":190}}     | REJECTED  | CODE
            400 | {"error":{"message":"Invalid verification code format."}}                     | REJECTED  | CODE
            400 | {"error":{"message":"Error validating access token","code":190}}              | REJECTED  | REVOKED
            401 | {"error":{"code":190}}                                                        | REJECTED  | REVOKED
            401 | {}                                                                            | REJECTED  | UNKNOWN
            400 | {"error":{"error_user_msg":"client secret"}}                                  | REJECTED  | UNKNOWN
            302 | {}                                                                            | REJECTED  | UNKNOWN
            400 | {"error":{"code":100,"error_subcode":33}}                                     | REJECTED  | Meta no la acepta: Meta no encuentra esa cuenta o la clave no tiene acceso a ella
            500 | no es JSON                                                                    | UNCERTAIN | Meta tuvo un fallo interno (error 500)
            500 | {"error":{"message":"client secret"}}                                         | UNCERTAIN | SECRET
            """)
    void classifiesTheErrorsOfTheLogin(int status, String body, Kind kind, String message) {
        meta.answer(Reply.of(status, body));
        assertFailure(() -> gateway.verifyApp("1", "s"), kind, MESSAGES.getOrDefault(message, message));
        assertThat(recorded.calls()).containsExactly("Instagram | oauth_verify_app | null | error");
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 201, 299})
    void anySuccessCodeIsAccepted(int status) {
        meta.answer(Reply.of(status, "{\"access_token\":\"t\",\"error\":{\"message\":\"client secret\"}}"));
        assertThat(gateway.toLongLived("1", "s", "c").value()).isEqualTo("t");
    }

    @Test
    void redirectionsAreNotFollowed() {
        meta.answer(request -> request.path().endsWith("/access_token") ? Reply.redirect("/otro") : Reply.ok("{}"));
        assertFailure(() -> gateway.verifyApp("1", "s"), Kind.REJECTED, UNKNOWN);
        assertThat(meta.requests()).hasSize(1);
    }

    @Test
    void ifMetaCannotBeReachedNothingIsKnown() {
        var offline = new HttpMetaOAuthGateway(LocalHttpServer.UNREACHABLE, "https://dialogo.test", "v23.0", recorded.external());
        InstagramException e = failure(() -> offline.verifyApp("1", "s"));
        assertThat(e.kind()).isEqualTo(Kind.UNCERTAIN);
        assertThat(e.getMessage()).startsWith("No se pudo conectar con Meta: ").doesNotContain("client_secret");
    }

    @Test
    void anInterruptedCallKeepsTheThreadInterrupted() {
        Thread.currentThread().interrupt();
        InstagramException e = failure(() -> gateway.pages("k"));
        assertThat(Thread.interrupted()).isTrue();
        assertThat(e.kind()).isEqualTo(Kind.UNCERTAIN);
        assertThat(e.getMessage()).isEqualTo("Llamada a Meta interrumpida");
    }
}
