package com.socialhub.platform;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SocialHubPropertiesUnitTest {

    @Test
    void missingSectionsGetTheirDefaults() {
        var p = new SocialHubProperties("datos", null, null, null);
        assertThat(p.dataDir()).isEqualTo("datos");
        assertThat(p.postgres()).isEqualTo(new SocialHubProperties.Postgres(54329, 90, "", ""));
        assertThat(p.demo()).isEqualTo(new SocialHubProperties.Demo(true, true, 1500));
        assertThat(p.defaultMode()).isEqualTo(AppMode.REAL);
    }

    @Test
    void sectionsThatAreGivenAreKept() {
        var postgres = new SocialHubProperties.Postgres(1, 2, "bin", "run");
        var demo = new SocialHubProperties.Demo(false, false, 5);
        var p = new SocialHubProperties(null, postgres, demo, AppMode.DEMO);
        assertThat(p.postgres()).isSameAs(postgres);
        assertThat(p.demo()).isSameAs(demo);
        assertThat(p.defaultMode()).isEqualTo(AppMode.DEMO);
    }
}
