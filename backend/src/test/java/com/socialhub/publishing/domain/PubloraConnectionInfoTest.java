package com.socialhub.publishing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PubloraConnectionInfoTest {

    @Test
    void theLabelShowsTheUsernameWhenThereIsOne() {
        PubloraConnectionInfo info = new PubloraConnectionInfo("instagram-1", "instagram", "ana.cafe", "Ana P", true);

        assertThat(info.label()).isEqualTo("instagram · ana.cafe");
    }

    @Test
    void theLabelShowsTheDisplayNameWhenThereIsNoUsername() {
        PubloraConnectionInfo info = new PubloraConnectionInfo("instagram-1", "instagram", null, "Ana P", true);

        assertThat(info.label()).isEqualTo("instagram · Ana P");
    }

    @Test
    void theLabelFallsBackToTheIdWhenThereIsNeitherName() {
        PubloraConnectionInfo info = new PubloraConnectionInfo("instagram-1", "instagram", null, null, true);

        assertThat(info.label()).isEqualTo("instagram · instagram-1");
    }
}
