package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.ai.domain.AiRequestType;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AiStandingRulesUnitTest {

    private static Set<AiRequestType> with(String rule) {
        EnumSet<AiRequestType> set = EnumSet.noneOf(AiRequestType.class);
        for (AiRequestType t : AiRequestType.values()) if (AiStandingRules.forType(t).contains(rule)) set.add(t);
        return set;
    }

    @Test
    void theCitationRuleIsOnlyForSpecAndCaptions() {
        assertThat(with(AiStandingRules.CITATIONS)).containsExactlyInAnyOrder(AiRequestType.WEEKLY_SPEC, AiRequestType.CAPTIONS);
    }

    @Test
    void theSkillRulesAreOnlyForSpecCaptionsBrandKitAndQualityReview() {
        Set<AiRequestType> expected = EnumSet.of(AiRequestType.WEEKLY_SPEC, AiRequestType.CAPTIONS, AiRequestType.BRAND_KIT, AiRequestType.QUALITY_REVIEW);
        assertThat(with(AiStandingRules.NO_AI_IMAGES)).isEqualTo(expected);
        assertThat(with(AiStandingRules.LITERAL_VERSES)).isEqualTo(expected);
        assertThat(with(AiStandingRules.BRAND_COLOR)).isEqualTo(expected);
    }

    @Test
    void everyTypeHasTheCommonRulesAndOnlyCancelHasItsOwn() {
        for (AiRequestType t : AiRequestType.values()) {
            assertThat(AiStandingRules.forType(t)).contains(AiStandingRules.ASK_HUMAN, AiStandingRules.USE_ANSWERS, AiStandingRules.NEVER_SILENT);
        }
        assertThat(with(AiStandingRules.PUBLER_CANCEL_ONLY)).containsExactly(AiRequestType.PUBLER_CANCEL);
        assertThat(Arrays.stream(AiRequestType.values()).filter(AiStandingRules::quotes).toList())
                .containsExactlyInAnyOrder(AiRequestType.WEEKLY_SPEC, AiRequestType.CAPTIONS);
    }
}
