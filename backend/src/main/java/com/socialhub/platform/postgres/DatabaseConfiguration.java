package com.socialhub.platform.postgres;

import com.socialhub.platform.AppMode;
import com.socialhub.platform.AppModeHolder;
import com.socialhub.platform.AppPaths;
import com.socialhub.platform.SocialHubProperties;
import com.socialhub.platform.diagnostics.StartupLog;
import com.socialhub.platform.observability.ExternalCalls;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * PostgreSQL incluido con una base de datos por modo (real y demo). La aplicación usa un único {@link DataSource}
 * que, en cada conexión, apunta a la base de datos del modo actual. Flyway migra las dos al arrancar.
 */
@Configuration(proxyBeanMethods = false)
class DatabaseConfiguration {

    @Bean(initMethod = "start", destroyMethod = "stop")
    EmbeddedPostgres embeddedPostgres(AppPaths paths, SocialHubProperties properties, ExternalCalls calls) {
        SocialHubProperties.Postgres pg = properties.postgres();
        Path runtime = pg.runtimeDir() == null || pg.runtimeDir().isBlank() ? paths.runtime() : Path.of(pg.runtimeDir());
        PostgresBinaries binaries = calls.call("postgres", "extract-binaries", runtime.toString(),
                () -> PostgresBinaries.resolve(pg.binariesDir(), runtime.toAbsolutePath()));
        return new EmbeddedPostgres(binaries, paths.postgresData(), paths.logs(), pg.port(), pg.startTimeoutSeconds(), calls);
    }

    @Bean(destroyMethod = "close")
    ModeDataSources modeDataSources(EmbeddedPostgres postgres, ExternalCalls calls) {
        Map<AppMode, HikariDataSource> pools = new EnumMap<>(AppMode.class);
        for (AppMode mode : AppMode.values()) {
            HikariDataSource pool = pool(postgres, mode, size(mode), mode.name().toLowerCase());
            StartupLog.phase("Flyway: migrando la base de datos " + mode.database());
            calls.run("postgres", "migrate", mode.database(), () -> Flyway.configure()
                    .dataSource(pool)
                    .locations("classpath:db/migration")
                    .load()
                    .migrate());
            StartupLog.phase("Flyway: base de datos " + mode.database() + " al día");
            pools.put(mode, pool);
        }
        // Una por cada transacción que pueda haber a la vez: cada una retiene la suya hasta terminar
        int transactions = Arrays.stream(AppMode.values()).mapToInt(DatabaseConfiguration::size).sum();
        HikariDataSource settings = pool(postgres, AppMode.REAL, transactions, "ajustes");
        settings.setMinimumIdle(2);
        return new ModeDataSources(pools, settings);
    }

    private static int size(AppMode mode) { return mode == AppMode.REAL ? 8 : 4; }

    private static HikariDataSource pool(EmbeddedPostgres postgres, AppMode mode, int size, String name) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(postgres.jdbcUrl(mode.database()));
        config.setUsername(EmbeddedPostgres.USER);
        config.setPassword("");
        config.setMaximumPoolSize(size);
        config.setPoolName("socialhub-" + name);
        return new HikariDataSource(config);
    }

    @Bean
    @Primary
    DataSource dataSource(ModeDataSources pools, AppModeHolder mode) {
        return new ModeRoutingDataSource(pools, mode);
    }
}
