package com.socialhub.platform.postgres;

import com.socialhub.platform.AppMode;
import com.zaxxer.hikari.HikariDataSource;
import java.util.Map;
import javax.sql.DataSource;

/** Las conexiones a la base de datos de cada modo. Solo para quien necesite un modo concreto (los datos de ejemplo). */
public final class ModeDataSources implements AutoCloseable {

    private final Map<AppMode, HikariDataSource> pools;
    private final HikariDataSource settings;

    ModeDataSources(Map<AppMode, HikariDataSource> pools, HikariDataSource settings) {
        this.pools = Map.copyOf(pools);
        this.settings = settings;
    }

    public DataSource of(AppMode mode) { return pools.get(mode); }

    /**
     * Conexiones aparte a la base de datos real, para lo que siempre se guarda en ella (ajustes y avisos). Se usan a menudo
     * dentro de una transacción que ya ocupa una conexión de su modo: si salieran del mismo grupo, con todas ocupadas cada
     * transacción esperaría a las demás. Dentro de una transacción, Spring no la suelta hasta el final, así que hay una por
     * cada transacción que pueda haber a la vez.
     */
    public DataSource settings() { return settings; }

    /** Dirección JDBC de la base de datos de un modo, para quien necesite conexiones propias (restaurar copias). */
    public String jdbcUrl(AppMode mode) { return pools.get(mode).getJdbcUrl(); }

    /** Usuario de PostgreSQL de SocialHub (sin contraseña: solo escucha en 127.0.0.1). */
    public String user() { return EmbeddedPostgres.USER; }

    @Override
    public void close() {
        settings.close();
        pools.values().forEach(HikariDataSource::close);
    }
}
