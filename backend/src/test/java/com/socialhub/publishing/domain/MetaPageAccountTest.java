package com.socialhub.publishing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MetaPageAccountTest {

    @Test
    void aPageHasInstagramWhenItsAccountHasAnIdAndAUsername() {
        assertThat(new MetaPageAccount("Página", "17841", "ana.cafe").hasInstagram()).isTrue();
    }

    @Test
    void aPageWithoutAnInstagramIdHasNoInstagram() {
        assertThat(new MetaPageAccount("Página", null, "ana.cafe").hasInstagram()).isFalse();
    }

    @Test
    void aPageWithoutAUsernameHasNoInstagram() {
        assertThat(new MetaPageAccount("Página", "17841", null).hasInstagram()).isFalse();
    }

    @Test
    void aPageWithNeitherHasNoInstagram() {
        assertThat(new MetaPageAccount("Página", null, null).hasInstagram()).isFalse();
    }
}
