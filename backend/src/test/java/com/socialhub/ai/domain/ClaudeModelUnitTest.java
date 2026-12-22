package com.socialhub.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ClaudeModelUnitTest {

    @Test
    void upGoesOneLevelAndOpusStaysOpus() {
        assertThat(ClaudeModel.HAIKU.up()).isEqualTo(ClaudeModel.SONNET);
        assertThat(ClaudeModel.SONNET.up()).isEqualTo(ClaudeModel.OPUS);
        assertThat(ClaudeModel.OPUS.up()).isEqualTo(ClaudeModel.OPUS);
    }

    @Test
    void maxIsTheMoreCapableOneInAnyOrder() {
        assertThat(ClaudeModel.max(ClaudeModel.HAIKU, ClaudeModel.OPUS)).isEqualTo(ClaudeModel.OPUS);
        assertThat(ClaudeModel.max(ClaudeModel.OPUS, ClaudeModel.HAIKU)).isEqualTo(ClaudeModel.OPUS);
        assertThat(ClaudeModel.max(ClaudeModel.SONNET, ClaudeModel.SONNET)).isEqualTo(ClaudeModel.SONNET);
        assertThat(ClaudeModel.max(ClaudeModel.SONNET, ClaudeModel.HAIKU)).isEqualTo(ClaudeModel.SONNET);
    }

    @Test
    void theLabelHasOnlyTheFirstLetterInCapitals() {
        assertThat(ClaudeModel.HAIKU.label()).isEqualTo("Haiku");
        assertThat(ClaudeModel.OPUS.label()).isEqualTo("Opus");
    }
}
