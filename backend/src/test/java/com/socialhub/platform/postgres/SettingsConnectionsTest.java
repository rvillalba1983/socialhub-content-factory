package com.socialhub.platform.postgres;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.backup.domain.SettingsRepository;
import com.socialhub.factory.domain.NotifiedAlerts;
import com.socialhub.platform.AppMode;
import com.socialhub.platform.AppModeHolder;
import com.socialhub.promotion.domain.PublicShareMemo;
import com.socialhub.settings.domain.SettingStore;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Los ajustes se leen con una conexión propia, a menudo dentro de una transacción que ya tiene la suya. Si salieran del
 * mismo grupo, con todas las conexiones ocupadas por transacciones cada una esperaría a las demás (28 dic 2026: con ocho
 * lecturas de la fábrica a la vez, SocialHub se paraba 30 segundos y fallaban todas).
 */
@SpringBootTest(properties = {
        "socialhub.data-dir=target/it/${random.uuid}",
        "socialhub.postgres.port=0",
        "socialhub.postgres.runtime-dir=target/pg-runtime",
        "socialhub.demo.simulate=false",
        "socialhub.default-mode=DEMO"
})
class SettingsConnectionsTest {

    @Autowired ModeDataSources databases;
    @Autowired SettingStore settings;
    @Autowired SettingsRepository backupSettings;
    @Autowired PublicShareMemo shares;
    @Autowired NotifiedAlerts alerts;
    @Autowired PlatformTransactionManager transactions;

    @Test
    void settingsAreReadEvenWhenTransactionsHoldEveryConnection() throws Exception {
        var pool = (HikariDataSource) databases.of(AppMode.REAL);
        List<Connection> held = new ArrayList<>();
        try {
            for (int i = 0; i < pool.getMaximumPoolSize(); i++) held.add(pool.getConnection());
            assertThat(soon(() -> settings.get("no-existe"))).isEmpty();
            assertThat(soon(() -> backupSettings.get("no-existe"))).isEmpty();
            assertThat(soon(() -> shares.markedFor("no-existe"))).isEmpty();
            assertThat(soon(alerts::keys)).isNotNull();
        } finally {
            for (Connection connection : held) connection.close();
        }
    }

    /** Dentro de una transacción la conexión de ajustes no se suelta hasta el final: tiene que haber una para cada una. */
    @Test
    void everyPossibleTransactionCanReadASettingAtTheSameTime() throws Exception {
        List<AppMode> all = new ArrayList<>();
        for (AppMode mode : AppMode.values()) {
            int size = ((HikariDataSource) databases.of(mode)).getMaximumPoolSize();
            for (int i = 0; i < size; i++) all.add(mode);
        }
        var everyoneHasRead = new CountDownLatch(all.size());
        try (var threads = Executors.newFixedThreadPool(all.size())) {
            List<Future<Boolean>> results = all.stream().map(mode -> threads.submit(() -> AppModeHolder.callIn(mode,
                    () -> new TransactionTemplate(transactions).execute(status -> {
                        // La transacción ocupa la conexión de su modo desde que empieza
                        settings.get("no-existe");
                        everyoneHasRead.countDown();
                        try {
                            return everyoneHasRead.await(10, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            return false;
                        }
                    })))).toList();
            for (var result : results) assertThat(result.get(40, TimeUnit.SECONDS)).isTrue();
        }
    }

    private static <T> T soon(Supplier<T> read) {
        return CompletableFuture.supplyAsync(read).orTimeout(Duration.ofSeconds(5).toMillis(), TimeUnit.MILLISECONDS).join();
    }
}
