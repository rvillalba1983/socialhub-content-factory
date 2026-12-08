package com.socialhub.publishing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.socialhub.publishing.PublicationCitations.Declared;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Lectura de las citas que Claude declara, sin Spring: JSON de entrada, listas de salida. */
class PublicationCitationsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static JsonNode read(String json) {
        return JSON.readTree(json);
    }

    /** Un array con n citas válidas («cita 1», «cita 2»…) en el documento f.txt. */
    private static String citations(int n) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 1; i <= n; i++) {
            if (i > 1) sb.append(',');
            sb.append("{\"text\":\"cita ").append(i).append("\",\"source_file\":\"f.txt\"}");
        }
        return sb.append(']').toString();
    }

    /** Un array con una sola cita; sin ubicación si location es nulo. */
    private static String item(String text, String file, String location) {
        String loc = location == null ? "" : ",\"location\":\"" + location + "\"";
        return "[{\"text\":\"" + text + "\",\"source_file\":\"" + file + "\"" + loc + "}]";
    }

    @Test
    void aValueThatIsNotAnArrayGivesNoCitations() {
        assertThat(PublicationCitations.parse(read("{\"text\":\"x\",\"source_file\":\"f\"}"))).isEmpty();
        assertThat(PublicationCitations.parse(read("\"texto\""))).isEmpty();
    }

    @Test
    void aValidCitationKeepsItsTextDocumentAndLocationWithoutSurroundingSpaces() {
        List<Declared> list = PublicationCitations.parse(read(
                "[{\"text\":\"  uno dos  \",\"source_file\":\" poema.docx \",\"location\":\" pág. 3 \"}]"));
        assertThat(list).containsExactly(new Declared("uno dos", "poema.docx", "pág. 3"));
    }

    @Test
    void aCitationWithoutLocationOrWithABlankOneHasNoLocation() {
        List<Declared> list = PublicationCitations.parse(read(
                "[{\"text\":\"a\",\"source_file\":\"f\"},{\"text\":\"b\",\"source_file\":\"f\",\"location\":\"  \"}]"));
        assertThat(list).containsExactly(new Declared("a", "f", null), new Declared("b", "f", null));
    }

    @Test
    void aLocationThatIsNotAStringHasNoLocation() {
        assertThat(PublicationCitations.parse(read("[{\"text\":\"a\",\"source_file\":\"f\",\"location\":7}]")))
                .containsExactly(new Declared("a", "f", null));
    }

    @Test
    void itemsWithoutTextOrWithoutDocumentAreSkipped() {
        List<Declared> list = PublicationCitations.parse(read(
                "[{\"text\":\"\",\"source_file\":\"f\"},{\"text\":\"b\"},{\"source_file\":\"c.pdf\"},"
                        + "{\"text\":\"  \",\"source_file\":\"c.pdf\"},{\"text\":\"ok\",\"source_file\":\"f.txt\"}]"));
        assertThat(list).containsExactly(new Declared("ok", "f.txt", null));
    }

    @Test
    void parseOneGivesNullWithoutTextOrDocumentAndTheCitationOtherwise() {
        assertThat(PublicationCitations.parseOne(read("{\"text\":\"\",\"source_file\":\"f\"}"))).isNull();
        assertThat(PublicationCitations.parseOne(read("{\"text\":\"t\"}"))).isNull();
        assertThat(PublicationCitations.parseOne(read("{\"text\":\"t\",\"source_file\":\"f\"}")))
                .isEqualTo(new Declared("t", "f", null));
    }

    @Test
    void twentyCitationsAreTheMaximum() {
        assertThat(PublicationCitations.parse(read(citations(PublicationCitations.MAX_PER_PUBLICATION))))
                .hasSize(PublicationCitations.MAX_PER_PUBLICATION);
        assertThatThrownBy(() -> PublicationCitations.parse(read(citations(21))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Demasiadas citas en una publicación (máximo 20)");
    }

    @Test
    void itemsWithoutTextDoNotCountTowardsTheMaximum() {
        String json = "[{\"text\":\"\",\"source_file\":\"f\"}," + citations(20).substring(1);
        assertThat(PublicationCitations.parse(read(json))).hasSize(20);
    }

    @Test
    void theTextIsLimitedTo2000Characters() {
        assertThat(PublicationCitations.parse(read(item("x".repeat(2000), "f", null)))).hasSize(1);
        assertThatThrownBy(() -> PublicationCitations.parse(read(item("x".repeat(2001), "f", null))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Una cita es demasiado larga (texto de hasta 2000 caracteres)");
    }

    @Test
    void theDocumentNameIsLimitedTo500CharactersAndTheLocationTo200() {
        assertThat(PublicationCitations.parse(read(item("t", "d".repeat(500), null)))).hasSize(1);
        assertThatThrownBy(() -> PublicationCitations.parse(read(item("t", "d".repeat(501), null))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(PublicationCitations.parse(read(item("t", "f", "l".repeat(200))))).hasSize(1);
        assertThatThrownBy(() -> PublicationCitations.parse(read(item("t", "f", "l".repeat(201)))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
