package com.socialhub.publishing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RejectionReasonTest {

    @Test
    void eachReasonShowsItsSpanishLabel() {
        assertThat(RejectionReason.TONE.label()).isEqualTo("Tono");
        assertThat(RejectionReason.REPEATED.label()).isEqualTo("Repetido");
        assertThat(RejectionReason.OFF_BRAND.label()).isEqualTo("Fuera de la marca");
        assertThat(RejectionReason.WRONG_DATA.label()).isEqualTo("Error de datos");
        assertThat(RejectionReason.FORMAT.label()).isEqualTo("Formato");
        assertThat(RejectionReason.OTHER.label()).isEqualTo("Otro");
    }

    @Test
    void everyReasonHasALabel() {
        assertThat(RejectionReason.values()).allSatisfy(reason -> assertThat(reason.label()).isNotBlank());
    }
}
