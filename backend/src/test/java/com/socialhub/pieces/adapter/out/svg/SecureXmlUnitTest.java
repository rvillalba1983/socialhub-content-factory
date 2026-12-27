package com.socialhub.pieces.adapter.out.svg;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.xml.sax.SAXParseException;

class SecureXmlUnitTest {

    @Test
    void aPlainSvgIsParsedWithNamespacesAndSurroundingWhitespaceIsStripped() throws Exception {
        Document doc = SecureXml.parse("\n  <svg xmlns=\"http://www.w3.org/2000/svg\" width=\"10\"><rect id=\"a\"/></svg>  \n");
        assertThat(doc.getDocumentElement().getLocalName()).isEqualTo("svg");
        assertThat(doc.getDocumentElement().getNamespaceURI()).isEqualTo("http://www.w3.org/2000/svg");
        assertThat(doc.getElementsByTagNameNS("*", "rect").getLength()).isEqualTo(1);
    }

    @Test
    void aDoctypeIsRefusedEvenWithoutExternalReferences() {
        assertThatThrownBy(() -> SecureXml.parse("<!DOCTYPE svg [<!ENTITY a \"b\">]><svg>&a;</svg>"))
                .isInstanceOf(SAXParseException.class).hasMessageContaining("DOCTYPE");
    }

    @Test
    void anExternalEntityIsNeverResolved() {
        assertThatThrownBy(() -> SecureXml.parse("<!DOCTYPE svg [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><svg>&x;</svg>"))
                .isInstanceOf(SAXParseException.class);
    }

    @Test
    void malformedXmlIsRejected() {
        assertThatThrownBy(() -> SecureXml.parse("<svg><rect></svg>")).isInstanceOf(SAXParseException.class);
    }

    @Test
    void serializeWritesWithoutXmlDeclarationAndKeepsAccentsAndStructure() throws Exception {
        Document doc = SecureXml.parse("<svg xmlns=\"http://www.w3.org/2000/svg\"><text>ñandú — señal</text></svg>");
        String out = SecureXml.serialize(doc);
        assertThat(out).doesNotContain("<?xml");
        assertThat(out).isEqualTo("<svg xmlns=\"http://www.w3.org/2000/svg\"><text>ñandú — señal</text></svg>");
    }
}
