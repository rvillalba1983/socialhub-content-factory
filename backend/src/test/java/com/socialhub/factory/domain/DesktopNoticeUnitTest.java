package com.socialhub.factory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Los globos de Windows: uno por aviso nuevo (los que fallan primero) o uno solo si son muchos. */
class DesktopNoticeUnitTest {

    private static FactoryAlert alert(FactoryAlert.Kind kind, String title, String detail) {
        return new FactoryAlert(kind, FactoryAlert.TargetType.TASK, "id-" + title, "gen", title, detail);
    }

    @Test
    void noAlertsNoNotices() {
        assertThat(DesktopNotice.of(List.of())).isEmpty();
    }

    @Test
    void eachAlertIsItsOwnNoticeWithFailedOnesFirstKeepingTheirOrder() {
        var out = DesktopNotice.of(List.of(alert(FactoryAlert.Kind.BLOCKED, "B1", "d1"), alert(FactoryAlert.Kind.FAILED, "F1", "d1"),
                alert(FactoryAlert.Kind.FAILED, "F2", "  ")));
        assertThat(out).hasSize(3);
        assertThat(out).extracting(DesktopNotice::title).containsExactly("SocialHub: algo ha fallado", "SocialHub: algo ha fallado",
                "SocialHub: necesita tu atención");
        assertThat(out).extracting(DesktopNotice::message).containsExactly("F1. d1", "F2", "B1. d1");
    }

    @Test
    void threeNoticesStaySeparateAndFourAreGrouped() {
        var three = List.of(alert(FactoryAlert.Kind.BLOCKED, "a", "x"), alert(FactoryAlert.Kind.BLOCKED, "b", "x"), alert(FactoryAlert.Kind.BLOCKED, "c", "x"));
        assertThat(DesktopNotice.of(three)).hasSize(3);
        var four = List.of(alert(FactoryAlert.Kind.BLOCKED, "a", "x"), alert(FactoryAlert.Kind.BLOCKED, "b", "x"),
                alert(FactoryAlert.Kind.BLOCKED, "c", "x"), alert(FactoryAlert.Kind.BLOCKED, "d", "x"));
        assertThat(DesktopNotice.of(four)).containsExactly(new DesktopNotice("SocialHub: necesita tu atención",
                "Hay 4 avisos nuevos en «Necesita atención». Ábrelo en SocialHub para verlos."));
        var fourWithFailure = List.of(alert(FactoryAlert.Kind.BLOCKED, "a", "x"), alert(FactoryAlert.Kind.BLOCKED, "b", "x"),
                alert(FactoryAlert.Kind.BLOCKED, "c", "x"), alert(FactoryAlert.Kind.FAILED, "d", "x"));
        assertThat(DesktopNotice.of(fourWithFailure).getFirst().title()).isEqualTo("SocialHub: algo ha fallado");
        assertThat(DesktopNotice.MAX_SEPARATE).isEqualTo(3);
    }

    @Test
    void aMessageIsCutAtTwoHundredCharactersWithAnEllipsis() {
        String exact = "x".repeat(200);
        assertThat(DesktopNotice.of(List.of(alert(FactoryAlert.Kind.FAILED, exact, ""))).getFirst().message()).isEqualTo(exact);
        String over = "x".repeat(201);
        assertThat(DesktopNotice.of(List.of(alert(FactoryAlert.Kind.FAILED, over, ""))).getFirst().message()).isEqualTo("x".repeat(199) + "…");
        assertThat(DesktopNotice.of(List.of(alert(FactoryAlert.Kind.FAILED, "t".repeat(198) + " ", "yyy"))).getFirst().message())
                .hasSize(199).endsWith("t…");
    }

    @Test
    void aNullDetailCountsAsEmpty() {
        var nullDetail = new FactoryAlert(FactoryAlert.Kind.FAILED, FactoryAlert.TargetType.TASK, "i", "s", "Título", null);
        assertThat(DesktopNotice.of(List.of(nullDetail)).getFirst().message()).isEqualTo("Título");
    }
}
