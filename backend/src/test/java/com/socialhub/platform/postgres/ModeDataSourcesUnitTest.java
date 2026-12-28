package com.socialhub.platform.postgres;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.platform.AppMode;
import com.zaxxer.hikari.HikariDataSource;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Un grupo de conexiones por modo y otro para los ajustes (sin PostgreSQL: ninguno llega a conectarse). */
class ModeDataSourcesUnitTest {

    private final HikariDataSource real = new HikariDataSource();
    private final HikariDataSource demo = new HikariDataSource();
    private final HikariDataSource settings = new HikariDataSource();
    private final ModeDataSources databases = new ModeDataSources(Map.of(AppMode.REAL, real, AppMode.DEMO, demo), settings);

    @Test
    void theSettingsHaveTheirOwnConnectionsApartFromThoseOfEachMode() {
        real.setJdbcUrl("jdbc:postgresql://127.0.0.1:1/socialhub");
        assertThat(databases.of(AppMode.REAL)).isSameAs(real);
        assertThat(databases.of(AppMode.DEMO)).isSameAs(demo);
        assertThat(databases.settings()).isSameAs(settings).isNotSameAs(real);
        assertThat(databases.jdbcUrl(AppMode.REAL)).isEqualTo("jdbc:postgresql://127.0.0.1:1/socialhub");
        assertThat(databases.user()).isEqualTo(EmbeddedPostgres.USER);
    }

    @Test
    void closingClosesThemAll() {
        databases.close();
        assertThat(real.isClosed()).isTrue();
        assertThat(demo.isClosed()).isTrue();
        assertThat(settings.isClosed()).isTrue();
    }
}
