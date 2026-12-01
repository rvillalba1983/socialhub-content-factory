package com.socialhub.factory.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.platform.postgres.ModeDataSources;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** La tabla de alertas ya avisadas, con PostgreSQL de verdad: se guarda, no se duplica, sobrevive a un reinicio y se limpia. */
@SpringBootTest(properties = {
        "socialhub.data-dir=target/it/${random.uuid}",
        "socialhub.postgres.port=0",
        "socialhub.postgres.runtime-dir=target/pg-runtime",
        "socialhub.demo.simulate=false",
        "socialhub.default-mode=DEMO"
})
class JdbcNotifiedAlertsTest {

    @Autowired ModeDataSources databases;
    JdbcNotifiedAlerts store;

    @BeforeEach
    void clean() {
        store = new JdbcNotifiedAlerts(databases);
        store.retainOnly(List.of());
    }

    @Test
    void savesWithoutDuplicatesAndAFreshStoreSeesThem() {
        assertThat(store.keys()).isEmpty();
        store.add(List.of("FAILED|PUBLICATION|p1|Reel", "BLOCKED|TASK|t1|En cola: x"));
        store.add(List.of("FAILED|PUBLICATION|p1|Reel")); // repetida: no falla ni duplica

        // Un almacén nuevo sobre la misma base de datos = SocialHub reiniciado
        assertThat(new JdbcNotifiedAlerts(databases).keys())
                .containsExactlyInAnyOrder("FAILED|PUBLICATION|p1|Reel", "BLOCKED|TASK|t1|En cola: x");
    }

    @Test
    void forgetsWhatIsNotCurrentAnymore() {
        store.add(List.of("a", "b", "c"));

        store.retainOnly(List.of("b", "z"));
        assertThat(store.keys()).containsExactly("b");

        store.retainOnly(List.of());
        assertThat(store.keys()).isEmpty();
    }

    @Test
    void keysWithQuotesAndAccentsWork() {
        String key = "FAILED|PUBLICATION|p1|La cuenta «Lito's» \"x\"";
        store.add(List.of(key));
        assertThat(store.keys()).containsExactly(key);
        store.retainOnly(List.of(key));
        assertThat(store.keys()).containsExactly(key);
    }
}
