package com.socialhub.pieces.adapter.out.svg;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Font;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Los casos justos de {@link TextFitter}: lo que cabe por exactamente un píxel, una línea o una letra. */
class TextFitterBoundariesUnitTest {

    private static Font base;

    @BeforeAll
    static void loadFont() throws Exception {
        try (InputStream in = TextFitter.class.getResourceAsStream("/fonts/DejaVuSerif-Bold.ttf")) {
            base = Font.createFont(Font.TRUETYPE_FONT, in);
        }
    }

    private static double w(String text, int size) { return TextFitter.width(text, TextFitter.derive(base, size, 0)); }

    private static TextFitter.Result fit(String text, double boxW, double boxH, int max, int min, int maxLines) {
        return TextFitter.fit(text, base, boxW, boxH, max, min, 1.0, maxLines, 0);
    }

    @Test
    void aBoxHeightOfExactlyOneLineStillAllowsThatLine() {
        TextFitter.Result r = fit("Hola", 1000, 20, 20, 10, 5);
        assertThat(r.size()).isEqualTo(20);
        assertThat(r.lines()).containsExactly("Hola");
    }

    @Test
    void aBlockThatFillsTheHeightExactlyKeepsTheSize() {
        TextFitter.Result r = fit("a\nb", 1000, 40, 20, 10, 5);
        assertThat(r.size()).isEqualTo(20);
        assertThat(r.lines()).containsExactly("a", "b");
        assertThat(r.truncated()).isFalse();
    }

    @Test
    void aLineAsWideAsTheBoxFits() {
        TextFitter.Result r = fit("Granada", w("Granada", 20), 100, 20, 10, 5);
        assertThat(r.size()).isEqualTo(20);
        assertThat(r.lines()).containsExactly("Granada");
    }

    @Test
    void twoWordsThatFillTheBoxWidthExactlyShareALine() {
        TextFitter.Result r = fit("aa bb", w("aa bb", 20), 100, 20, 20, 5);
        assertThat(r.lines()).containsExactly("aa bb");
    }

    @Test
    void moreParagraphsThanLinesAreNotSilentlyCutOff() {
        // con 40 de alto, a 20 solo caben 2 líneas: las 3 piden bajar el tamaño, no perder la tercera
        TextFitter.Result r = fit("a\nb\nc", 1000, 40, 20, 10, 10);
        assertThat(r.lines()).containsExactly("a", "b", "c");
        assertThat(r.size()).isEqualTo(13);
        assertThat(r.truncated()).isFalse();
    }

    @Test
    void leadingBlankLinesDoNotCountAgainstTheLimit() {
        TextFitter.Result r = fit("\n\nx\ny", 1000, 40, 20, 10, 2);
        assertThat(r.lines()).containsExactly("x", "y");
        assertThat(r.size()).isEqualTo(20);
    }

    @Test
    void aWordAsWideAsTheBoxIsNotSplit() {
        // sin altura para ninguna línea al tamaño mínimo: se llega al reparto de emergencia
        TextFitter.Result r = fit("MMMM", w("MMMM", 20), 5, 20, 20, 5);
        assertThat(r.lines()).containsExactly("MMMM");
        assertThat(r.wordsSplit()).isFalse();
        assertThat(r.truncated()).isFalse();
    }

    @Test
    void aWordWiderThanTheBoxIsSplitWhereTheChunkFillsTheWidthExactly() {
        TextFitter.Result r = fit("MMMM", w("MM", 20), 100, 20, 20, 10);
        assertThat(r.lines()).containsExactly("MM", "MM");
        assertThat(r.wordsSplit()).isTrue();
    }

    @Test
    void aSplitWordThatUsesExactlyTheAllowedLinesIsNotTruncated() {
        TextFitter.Result r = fit("MMMM", w("MM", 20), 100, 20, 20, 2);
        assertThat(r.lines()).containsExactly("MM", "MM");
        assertThat(r.truncated()).isFalse();
    }

    @Test
    void aWordTooLongAfterALineInAnotherParagraphLeavesNoBlankLine() {
        TextFitter.Result r = fit("ab\nMMMMMM", w("MMM", 20), 200, 20, 20, 10);
        assertThat(r.lines()).doesNotContain("");
        assertThat(r.lines()).containsExactly("ab", "MMM", "MMM");
    }

    @Test
    void theEllipsisIsKeptWhenItFitsTheWidthExactly() {
        TextFitter.Result r = fit("aaaa aaaa aaaa", w("aaaa aaaa…", 20), 100, 20, 20, 1);
        assertThat(r.truncated()).isTrue();
        assertThat(r.lines()).isEqualTo(List.of("aaaa aaaa…"));
    }

    @Test
    void theEllipsisShortensTheLineUntilItFits() {
        TextFitter.Result r = fit("aaaa aaaa aaaa", w("aaaa aaa…", 20), 100, 20, 20, 1);
        assertThat(r.lines()).isEqualTo(List.of("aaaa aaa…"));
    }

    @Test
    void aLineHeightAboveOneShrinksTheTextUntilTheTallBlockFits() {
        TextFitter.Result r = TextFitter.fit("a\nb\nc", base, 1000, 60, 20, 10, 1.5, 5, 0);
        assertThat(r.size()).isEqualTo(13);
        assertThat(r.lines()).containsExactly("a", "b", "c");
        assertThat(r.truncated()).isFalse();
    }

    @Test
    void theLineHeightLimitsHowManyLinesFitBeforeTheMaximumIsApplied() {
        TextFitter.Result r = TextFitter.fit("uno dos tres cuatro", base, w("uno dos", 20), 60, 20, 20, 1.5, 9, 0);
        assertThat(r.lines()).hasSize(2);
        assertThat(r.truncated()).isTrue();
    }
}
