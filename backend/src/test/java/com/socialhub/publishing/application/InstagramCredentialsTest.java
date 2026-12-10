package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.publishing.domain.SecretStore;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Las credenciales de la API oficial de Instagram sin Spring: la clave de usuario del sistema, la app de Meta, la
 * conexión por «Conectar con Instagram» (cómo se guarda y cómo se lee, también si el archivo está estropeado) y cuál de
 * las dos claves se usa. El almacén de secretos es uno en memoria.
 */
class InstagramCredentialsTest {

    static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    /** El almacén de secretos en memoria: lo que se guarda es lo que se lee. */
    static final class MemorySecrets implements SecretStore {
        final Map<String, String> values = new HashMap<>();

        @Override public Optional<String> get(String name) { return Optional.ofNullable(values.get(name)); }
        @Override public void put(String name, String value) { values.put(name, value); }
        @Override public void delete(String name) { values.remove(name); }
    }

    MemorySecrets secrets = new MemorySecrets();
    InstagramCredentials credentials;

    @BeforeEach
    void setUp() {
        credentials = new InstagramCredentials(secrets, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static InstagramCredentials.Connection connection(String token, Instant expiresAt, String name, String... usernames) {
        return new InstagramCredentials.Connection(token, expiresAt, name, List.of(usernames));
    }

    private JsonNode stored() {
        return JsonMapper.builder().build().readTree(secrets.values.get(InstagramCredentials.OAUTH));
    }

    // ------------------------------------------------------------------ Nombres de los secretos

    @Test
    void theSecretsHaveTheirOwnNames() {
        assertThat(InstagramCredentials.SYSTEM_KEY).isEqualTo("instagram-api");
        assertThat(InstagramCredentials.APP_ID).isEqualTo("instagram-app-id");
        assertThat(InstagramCredentials.APP_SECRET).isEqualTo("instagram-app-secret");
        assertThat(InstagramCredentials.OAUTH).isEqualTo("instagram-oauth");
    }

    // ------------------------------------------------------------------ Clave del sistema y app de Meta

    @Test
    void theSystemKeyIsWhatIsStoredUnderItsName() {
        assertThat(credentials.systemKey()).isEmpty();

        secrets.put("instagram-api", "clave-sistema");

        assertThat(credentials.systemKey()).contains("clave-sistema");
    }

    @Test
    void theAppIdAndTheSecretAreReadSeparately() {
        assertThat(credentials.appId()).isEmpty();
        assertThat(credentials.appSecret()).isEmpty();

        secrets.put("instagram-app-id", "123456789012");
        secrets.put("instagram-app-secret", "abcdefghijklmnop");

        assertThat(credentials.appId()).contains("123456789012");
        assertThat(credentials.appSecret()).contains("abcdefghijklmnop");
    }

    @Test
    void saveAppStoresTheIdAndTheSecret() {
        credentials.saveApp("123456789012", "abcdefghijklmnop");

        assertThat(secrets.values).containsEntry("instagram-app-id", "123456789012")
                .containsEntry("instagram-app-secret", "abcdefghijklmnop");
    }

    @Test
    void saveAppWithoutASecretKeepsTheOneStored() {
        credentials.saveApp("123456789012", "abcdefghijklmnop");

        credentials.saveApp("999999999999", null);

        assertThat(secrets.values).containsEntry("instagram-app-id", "999999999999")
                .containsEntry("instagram-app-secret", "abcdefghijklmnop");
    }

    @Test
    void deleteAppRemovesTheIdAndTheSecretButNotTheRest() {
        credentials.saveApp("123456789012", "abcdefghijklmnop");
        secrets.put("instagram-api", "clave-sistema");

        credentials.deleteApp();

        assertThat(secrets.values).containsOnlyKeys("instagram-api");
    }

    // ------------------------------------------------------------------ Guardar la conexión

    @Test
    void saveConnectionWritesTheTokenTheExpiryTheNameAndTheAccounts() {
        credentials.saveConnection(connection("EAAB.token", Instant.parse("2027-01-30T12:00:00Z"), "Raúl", "marca", "otra"));

        JsonNode node = stored();
        assertThat(node.path("token").asString("")).isEqualTo("EAAB.token");
        assertThat(node.path("expires_at").asString("")).isEqualTo("2027-01-30T12:00:00Z");
        assertThat(node.path("name").asString("")).isEqualTo("Raúl");
        assertThat(node.path("usernames").size()).isEqualTo(2);
        assertThat(node.path("usernames").get(0).asString("")).isEqualTo("marca");
        assertThat(node.path("usernames").get(1).asString("")).isEqualTo("otra");
    }

    @Test
    void saveConnectionWithoutANameLeavesTheNameOut() {
        credentials.saveConnection(new InstagramCredentials.Connection("EAAB.token", NOW.plus(Duration.ofDays(30)), null, List.of()));

        JsonNode node = stored();
        assertThat(node.has("name")).isFalse();
        assertThat(node.path("usernames").isArray()).isTrue();
        assertThat(node.path("usernames").size()).isZero();
    }

    // ------------------------------------------------------------------ Leer la conexión

    @Test
    void withoutAStoredConnectionThereIsNone() {
        assertThat(credentials.connection()).isEmpty();
    }

    @Test
    void aSavedConnectionIsReadBackWhole() {
        var saved = connection("EAAB.token", Instant.parse("2027-01-30T12:00:00Z"), "Raúl", "marca", "otra");
        credentials.saveConnection(saved);

        assertThat(credentials.connection()).contains(saved);
    }

    @Test
    void aConnectionWithoutNameOrAccountsIsReadBackWithoutThem() {
        var saved = new InstagramCredentials.Connection("EAAB.token", Instant.parse("2027-01-30T12:00:00Z"), null, List.of());
        credentials.saveConnection(saved);

        assertThat(credentials.connection()).contains(saved);
    }

    @Test
    void anEmptyNameIsReadAsNoName() {
        secrets.put("instagram-oauth", "{\"token\":\"t\",\"expires_at\":\"2027-01-30T12:00:00Z\",\"name\":\"\",\"usernames\":[\"a\"]}");

        assertThat(credentials.connection()).contains(connection("t", Instant.parse("2027-01-30T12:00:00Z"), null, "a"));
    }

    @Test
    void aConnectionWithoutAccountsListIsReadWithNone() {
        secrets.put("instagram-oauth", "{\"token\":\"t\",\"expires_at\":\"2027-01-30T12:00:00Z\"}");

        assertThat(credentials.connection()).contains(connection("t", Instant.parse("2027-01-30T12:00:00Z"), null));
    }

    @Test
    void aConnectionWithoutTokenOrExpiryIsIgnored() {
        secrets.put("instagram-oauth", "{\"expires_at\":\"2027-01-30T12:00:00Z\"}");
        assertThat(credentials.connection()).isEmpty();

        secrets.put("instagram-oauth", "{\"token\":\"t\"}");
        assertThat(credentials.connection()).isEmpty();

        secrets.put("instagram-oauth", "{\"token\":\"\",\"expires_at\":\"2027-01-30T12:00:00Z\"}");
        assertThat(credentials.connection()).isEmpty();

        secrets.put("instagram-oauth", "{\"token\":\"t\",\"expires_at\":\"\"}");
        assertThat(credentials.connection()).isEmpty();
    }

    @Test
    void aStoredConnectionThatCannotBeReadIsIgnored() {
        secrets.put("instagram-oauth", "esto no es JSON {");
        assertThat(credentials.connection()).isEmpty();

        secrets.put("instagram-oauth", "{\"token\":\"t\",\"expires_at\":\"mañana\"}");
        assertThat(credentials.connection()).isEmpty();
    }

    @Test
    void deleteConnectionRemovesOnlyTheConnection() {
        credentials.saveConnection(connection("EAAB.token", NOW.plus(Duration.ofDays(30)), "Raúl"));
        secrets.put("instagram-api", "clave-sistema");

        credentials.deleteConnection();

        assertThat(secrets.values).containsOnlyKeys("instagram-api");
        assertThat(credentials.connection()).isEmpty();
    }

    // ------------------------------------------------------------------ La conexión vigente y la clave que se usa

    @Test
    void aConnectionThatHasNotExpiredIsValid() {
        var saved = connection("EAAB.token", NOW.plusSeconds(1), "Raúl", "marca");
        credentials.saveConnection(saved);

        assertThat(credentials.validConnection()).contains(saved);
    }

    @Test
    void aConnectionThatExpiresRightNowIsNotValid() {
        credentials.saveConnection(connection("EAAB.token", NOW, "Raúl"));

        assertThat(credentials.validConnection()).isEmpty();
        assertThat(credentials.connection()).isPresent();
    }

    @Test
    void withoutAConnectionThereIsNoValidOne() {
        assertThat(credentials.validConnection()).isEmpty();
    }

    @Test
    void theActiveKeyIsTheConnectionWhileItLasts() {
        secrets.put("instagram-api", "clave-sistema");
        credentials.saveConnection(connection("EAAB.token", NOW.plus(Duration.ofDays(30)), "Raúl"));

        assertThat(credentials.activeToken()).contains("EAAB.token");
    }

    @Test
    void theActiveKeyFallsBackToTheSystemKeyWhenTheConnectionExpired() {
        secrets.put("instagram-api", "clave-sistema");
        credentials.saveConnection(connection("EAAB.token", NOW.minusSeconds(1), "Raúl"));

        assertThat(credentials.activeToken()).contains("clave-sistema");
    }

    @Test
    void theActiveKeyIsTheSystemKeyWithoutAConnection() {
        secrets.put("instagram-api", "clave-sistema");

        assertThat(credentials.activeToken()).contains("clave-sistema");
    }

    @Test
    void thereIsNoActiveKeyWithoutAnything() {
        assertThat(credentials.activeToken()).isEmpty();
    }

    @Test
    void anExpiredConnectionAloneGivesNoActiveKey() {
        credentials.saveConnection(connection("EAAB.token", NOW.minusSeconds(1), "Raúl"));

        assertThat(credentials.activeToken()).isEmpty();
    }
}
