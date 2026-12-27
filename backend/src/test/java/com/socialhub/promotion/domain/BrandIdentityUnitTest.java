package com.socialhub.promotion.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** La identidad de marca: se limpia al crear y solo cuenta lo rellenado al contárselo a Claude. */
class BrandIdentityUnitTest {

    @Test
    void textsAreStrippedAndNullsBecomeEmpty() {
        BrandIdentity id = new BrandIdentity("  Cercano ", null, null, null, null, null, " Lora ", "", null, " ", "  ", null);
        assertThat(id.tone()).isEqualTo("Cercano");
        assertThat(id.audience()).isEmpty();
        assertThat(id.font()).isEqualTo("Lora");
        assertThat(id.photoStyle()).isEmpty();
        assertThat(id.callToAction()).isEmpty();
        assertThat(id.forbiddenTopics()).isEmpty();
    }

    @Test
    void listsAreStrippedWithoutBlanksOrDuplicates() {
        BrandIdentity id = new BrandIdentity("", "", List.of(" a ", "", "a", "  ", "b"), List.of("x", " x"), List.of(" gratis "),
                List.of("#fff", "#fff ", "#000"), "", "", "", "", "", "");
        assertThat(id.forbiddenTopics()).containsExactly("a", "b");
        assertThat(id.preferredExpressions()).containsExactly("x");
        assertThat(id.forbiddenExpressions()).containsExactly("gratis");
        assertThat(id.colors()).containsExactly("#fff", "#000");
    }

    @Test
    void theEmptyIdentityHasNothingForClaude() {
        assertThat(BrandIdentity.EMPTY.forAi()).isEmpty();
        assertThat(BrandIdentity.EMPTY.tone()).isEmpty();
        assertThat(BrandIdentity.EMPTY.colors()).isEmpty();
    }

    @Test
    void forAiNamesEveryFieldInOrderAndSkipsEmptyOnes() {
        BrandIdentity id = new BrandIdentity("t", "a", List.of("ft"), List.of("pe"), List.of("fe"), List.of("c"), "f", "l", "vs", "ps", "cta", "h");
        assertThat(id.forAi().entrySet()).extracting(Map.Entry::getKey).containsExactly("tone", "audience", "forbidden_topics",
                "preferred_expressions", "forbidden_expressions", "colors", "font", "logo", "visual_style", "photo_style",
                "call_to_action", "fixed_hashtags");
        assertThat(id.forAi()).containsEntry("tone", "t").containsEntry("forbidden_topics", List.of("ft")).containsEntry("fixed_hashtags", "h");
        BrandIdentity some = new BrandIdentity("", "a", List.of(), List.of(), List.of("fe"), List.of(), "", "", "", "", "", "h");
        assertThat(some.forAi()).containsOnlyKeys("audience", "forbidden_expressions", "fixed_hashtags");
    }
}
