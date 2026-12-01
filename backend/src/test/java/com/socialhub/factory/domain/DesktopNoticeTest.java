package com.socialhub.factory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Qué es «el mismo aviso» y qué se enseña en el globo. */
class DesktopNoticeTest {

    static FactoryAlert alert(FactoryAlert.Kind kind, FactoryAlert.TargetType type, String id, String title, String detail) {
        return new FactoryAlert(kind, type, id, "pub", title, detail);
    }

    @Test
    void theSameAlertKeepsItsIdentityWhenOnlyTheDetailChanges() {
        var before = alert(FactoryAlert.Kind.FAILED, FactoryAlert.TargetType.PUBLICATION, "p1", "Reel de Litoques", "Error 1");
        var after = alert(FactoryAlert.Kind.FAILED, FactoryAlert.TargetType.PUBLICATION, "p1", "Reel de Litoques", "Error 2");
        assertThat(after.identity()).isEqualTo(before.identity());
    }

    @Test
    void differentKindOrElementIsAnotherAlert() {
        var failed = alert(FactoryAlert.Kind.FAILED, FactoryAlert.TargetType.PUBLICATION, "p1", "Reel", "x");
        assertThat(alert(FactoryAlert.Kind.BLOCKED, FactoryAlert.TargetType.PUBLICATION, "p1", "Reel", "x").identity())
                .isNotEqualTo(failed.identity());
        assertThat(alert(FactoryAlert.Kind.FAILED, FactoryAlert.TargetType.PUBLICATION, "p2", "Reel", "x").identity())
                .isNotEqualTo(failed.identity());
    }

    @Test
    void aFullPublerAccountIsTheSameAlertWhateverTheWaitingCount() {
        var three = alert(FactoryAlert.Kind.BLOCKED, FactoryAlert.TargetType.STATION, "pub",
                "La cuenta «Lito» de Publer está llena: 3 publicaciones en espera", "x");
        var four = alert(FactoryAlert.Kind.BLOCKED, FactoryAlert.TargetType.STATION, "pub",
                "La cuenta «Lito» de Publer está llena: 4 publicaciones en espera", "x");
        var other = alert(FactoryAlert.Kind.BLOCKED, FactoryAlert.TargetType.STATION, "pub",
                "La cuenta «Otra» de Publer está llena: 1 publicación en espera", "x");
        assertThat(four.identity()).isEqualTo(three.identity());
        assertThat(other.identity()).isNotEqualTo(three.identity());
    }

    @Test
    void fewAlertsGetOneNoticeEachAndFailuresGoFirst() {
        var blocked = alert(FactoryAlert.Kind.BLOCKED, FactoryAlert.TargetType.PUBLICATION, "p1", "Choque de horario", "A las 10:00");
        var failed = alert(FactoryAlert.Kind.FAILED, FactoryAlert.TargetType.PUBLICATION, "p2", "Reel de Litoques", "Publora lo rechazó");

        List<DesktopNotice> notices = DesktopNotice.of(List.of(blocked, failed));

        assertThat(notices).containsExactly(
                new DesktopNotice("SocialHub: algo ha fallado", "Reel de Litoques. Publora lo rechazó"),
                new DesktopNotice("SocialHub: necesita tu atención", "Choque de horario. A las 10:00"));
    }

    @Test
    void manyAlertsAtOnceGoInASingleNotice() {
        var many = java.util.stream.IntStream.range(0, DesktopNotice.MAX_SEPARATE + 1)
                .mapToObj(i -> alert(FactoryAlert.Kind.BLOCKED, FactoryAlert.TargetType.PUBLICATION, "p" + i, "T" + i, "d")).toList();

        List<DesktopNotice> notices = DesktopNotice.of(many);

        assertThat(notices).hasSize(1);
        assertThat(notices.get(0).message()).contains("Hay 4 avisos nuevos");
    }

    @Test
    void aLongMessageIsCutAndNoAlertsMeansNoNotice() {
        var long_ = alert(FactoryAlert.Kind.FAILED, FactoryAlert.TargetType.TASK, "t", "T", "x".repeat(500));
        assertThat(DesktopNotice.of(List.of(long_)).get(0).message()).hasSize(DesktopNotice.MAX_MESSAGE).endsWith("…");
        assertThat(DesktopNotice.of(List.of())).isEmpty();
    }
}
