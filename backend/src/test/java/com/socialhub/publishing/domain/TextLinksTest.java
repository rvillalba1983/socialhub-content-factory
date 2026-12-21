package com.socialhub.publishing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextLinksTest {

    @Test
    void findsLinksWithoutTheirSurroundingPunctuationAndWithoutRepeats() {
        String text = "Mira https://litoques.es/libro. Y (http://a.org/x), o «https://litoques.es/libro»; también https://b.org/a_(b)!";
        assertThat(TextLinks.find(text)).containsExactly("https://litoques.es/libro", "http://a.org/x", "https://b.org/a_(b)");
    }

    @Test
    void noLinksInPlainTextOrNull() {
        assertThat(TextLinks.find("sin enlaces www.litoques.es")).isEmpty();
        assertThat(TextLinks.find(null)).isEmpty();
        assertThat(TextLinks.https("HTTPS://x.es")).isTrue();
        assertThat(TextLinks.https("http://x.es")).isFalse();
    }

    @Test
    void aLinkNeedsMoreThanTheBareSchemeAndOneCharacter() {
        // «http://a» tiene justo 8 caracteres: no cuenta; «https://a» tiene 9: sí
        assertThat(TextLinks.find("ver http://a ahora")).isEmpty();
        assertThat(TextLinks.find("ver https://a ahora")).containsExactly("https://a");
    }
}
