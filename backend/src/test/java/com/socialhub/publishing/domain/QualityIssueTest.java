package com.socialhub.publishing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.publishing.domain.QualityIssue.Level;
import com.socialhub.publishing.domain.QualityIssue.Source;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class QualityIssueTest {

    private static final Instant AT = Instant.parse("2026-12-08T10:00:00Z");

    @Test
    void aBlockingIssueIsOpenUntilSomeoneAcceptsIt() {
        QualityIssue issue = new QualityIssue("FORBIDDEN:compra ya", Source.CODE, "Frase prohibida", null, null);

        assertThat(issue.open()).isTrue();
        assertThat(issue.accepted("Es el nombre de la campaña", AT).open()).isFalse();
    }

    @Test
    void anInfoIssueIsNeverOpen() {
        assertThat(QualityIssue.info("LINK:https://a.es", "Enlace sin comprobar").open()).isFalse();
    }

    @Test
    void theShortConstructorMakesABlockingIssue() {
        QualityIssue issue = new QualityIssue("k", Source.CLAUDE, "m", null, null);

        assertThat(issue.level()).isEqualTo(Level.BLOCKING);
    }

    @Test
    void acceptingKeepsTheIssueAndRecordsTheReasonAndTheMoment() {
        QualityIssue issue = new QualityIssue("k", Source.CLAUDE, "m", null, null);

        QualityIssue accepted = issue.accepted("motivo", AT);

        assertThat(accepted).isEqualTo(new QualityIssue("k", Source.CLAUDE, "m", "motivo", AT, Level.BLOCKING));
    }
}
