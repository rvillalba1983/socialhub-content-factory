package com.socialhub.pieces.adapter.out.svg;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.xml.sax.SAXException;

class SecureXmlUnitTest {

    @Test
    void readsXmlWithNamespacesIgnoringSurroundingSpace() throws Exception {
        var doc = SecureXml.parse("  \n<svg xmlns=\"http://www.w3.org/2000/svg\"><g id=\"a\"/></svg>\n ");
        assertThat(doc.getDocumentElement().getLocalName()).isEqualTo("svg");
        assertThat(doc.getDocumentElement().getNamespaceURI()).isEqualTo("http://www.w3.org/2000/svg");
    }

    @Test
    void aDoctypeIsRejected() {
        assertThatThrownBy(() -> SecureXml.parse("<!DOCTYPE a [<!ENTITY x \"y\">]><a>&x;</a>")).isInstanceOf(SAXException.class);
    }

    @Test
    void malformedXmlIsRejected() {
        assertThatThrownBy(() -> SecureXml.parse("<a><b></a>")).isInstanceOf(SAXException.class);
    }

    @Test
    void serializesWithoutXmlDeclarationAndKeepsAccents() throws Exception {
        var doc = SecureXml.parse("<a><b t=\"ñ\">áé</b></a>");
        assertThat(SecureXml.serialize(doc)).isEqualTo("<a><b t=\"ñ\">áé</b></a>");
    }
}
