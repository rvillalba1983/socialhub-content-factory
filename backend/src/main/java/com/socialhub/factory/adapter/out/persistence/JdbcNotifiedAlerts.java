package com.socialhub.factory.adapter.out.persistence;

import com.socialhub.factory.domain.NotifiedAlerts;
import com.socialhub.platform.AppMode;
import com.socialhub.platform.postgres.ModeDataSources;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Tabla {@code notified_alert} de la base de datos real (los avisos solo se dan en modo real). */
@Component
class JdbcNotifiedAlerts implements NotifiedAlerts {

    private final JdbcClient jdbc;

    JdbcNotifiedAlerts(ModeDataSources databases) {
        this.jdbc = JdbcClient.create(databases.of(AppMode.REAL));
    }

    @Override
    public Set<String> keys() {
        return new HashSet<>(jdbc.sql("select alert_key from notified_alert").query(String.class).list());
    }

    @Override
    public void add(Collection<String> keys) {
        for (String key : keys) {
            jdbc.sql("insert into notified_alert (alert_key) values (?) on conflict (alert_key) do nothing").param(key).update();
        }
    }

    @Override
    public void retainOnly(Collection<String> current) {
        if (current.isEmpty()) {
            jdbc.sql("delete from notified_alert").update();
        } else {
            jdbc.sql("delete from notified_alert where alert_key <> all (?)").param(current.toArray(String[]::new)).update();
        }
    }
}
