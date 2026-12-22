package com.socialhub.pieces.adapter.out.svg;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Qué archivo de fuente se elige según la familia, el peso y el estilo. */
class BundledFontsUnitTest {

    private static String pick(String family, String weight, String style) {
        return BundledFonts.resolve(family, weight, style).orElseThrow().getPSName();
    }

    @ParameterizedTest(name = "{0} {1} {2} → {3}")
    @CsvSource(nullValues = "null", value = {
            "Fira Sans, null, null, FiraSans-Regular", "Fira Sans, normal, normal, FiraSans-Regular", "Fira Sans, '', null, FiraSans-Regular",
            "Fira Sans, 400, null, FiraSans-Regular", "Fira Sans, 449, null, FiraSans-Regular", "Fira Sans, 450, null, FiraSans-Medium",
            "Fira Sans, 500, null, FiraSans-Medium", "Fira Sans, 600, null, FiraSans-Bold", "Fira Sans, 550, null, FiraSans-Medium",
            "Fira Sans, 100, null, FiraSans-Regular", "Fira Sans, 900, null, FiraSans-Bold", "Fira Sans, 5000, null, FiraSans-Bold",
            "Fira Sans, 0, null, FiraSans-Regular", "Fira Sans, -50, null, FiraSans-Regular", "Fira Sans, bold, null, FiraSans-Bold",
            "Fira Sans, ' BOLD ', null, FiraSans-Bold", "Fira Sans, rara, null, FiraSans-Regular",
            "Crimson Text, 500, null, CrimsonText-SemiBold", "Crimson Text, 500, italic, CrimsonText-Italic",
            "Crimson Text, 700, ' Italic ', CrimsonText-Italic", "Crimson Text, 400, oblique, CrimsonText-Italic",
            "Crimson Text, 600, normal, CrimsonText-SemiBold", "Crimson Text, 649, null, CrimsonText-SemiBold",
            "Crimson Text, 650, null, CrimsonText-Bold",
            "Bebas Neue, 700, italic, BebasNeue-Regular", "Bebas Neue, bold, null, BebasNeue-Regular"})
    void picksTheClosestWeightAndTheItalicOnlyIfItExists(String family, String weight, String style, String expected) {
        assertThat(pick(family, weight, style)).isEqualTo(expected);
    }

    @Test
    void theFamilyIsTheFirstOfTheListWithoutQuotesAndIgnoringCase() {
        for (String family : new String[] {"fira sans", "FIRA SANS", "'Fira Sans', sans-serif", "\"Fira Sans\", serif",
                "  Fira Sans  ,serif", "Fira Sans", " 'Fira Sans' "}) {
            assertThat(pick(family, null, null)).as(family).isEqualTo("FiraSans-Regular");
        }
    }

    @Test
    void anUnknownOrMissingFamilyHasNoFont() {
        assertThat(BundledFonts.resolve("Comic Sans", "400", null)).isEmpty();
        assertThat(BundledFonts.resolve("serif, Fira Sans", "400", null)).isEmpty();
        assertThat(BundledFonts.resolve(null, "400", null)).isEmpty();
        assertThat(BundledFonts.resolve("", "400", null)).isEmpty();
    }

    @Test
    void theSameFileIsLoadedOnce() {
        assertThat(BundledFonts.resolve("Fira Sans", "400", null).orElseThrow())
                .isSameAs(BundledFonts.resolve("fira sans", "normal", "normal").orElseThrow());
    }

    @Test
    void theFamiliesAreListedInOrderForTheErrorMessages() {
        assertThat(BundledFonts.families()).containsExactly("Crimson Text", "Fira Sans", "Bebas Neue");
    }
}
