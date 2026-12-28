package com.socialhub.tools.adapter.out.imaging;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.tools.domain.ToolCheck;
import org.junit.jupiter.api.Test;

class ImagingToolUnitTest {

    private final ImagingTool tool = new ImagingTool();

    @Test
    void describesItself() {
        assertThat(tool.id()).isEqualTo("java2d");
        assertThat(tool.name()).isEqualTo("Imágenes (Java 2D)");
        assertThat(tool.description()).isEqualTo("Imagen: recorte, composición de textos y exportación JPG");
        assertThat(tool.license()).isEqualTo("Incluido en Java");
        assertThat(tool.capabilities()).containsExactly("carrusel", "historia");
    }

    @Test
    void theCheckComposesAnImageWithoutAScreen() {
        assertThat(tool.check()).isEqualTo(new ToolCheck(true, "Java " + Runtime.version().feature() + " · composición sin pantalla"));
    }
}
