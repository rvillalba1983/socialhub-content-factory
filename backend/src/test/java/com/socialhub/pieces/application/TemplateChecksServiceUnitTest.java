package com.socialhub.pieces.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.pieces.TemplateChecks;
import com.socialhub.pieces.domain.TemplateCheck;
import com.socialhub.pieces.domain.TemplateField;
import com.socialhub.pieces.domain.TemplateRender;
import com.socialhub.pieces.domain.TemplateRenderer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class TemplateChecksServiceUnitTest {

    private final TemplateRenderer renderer = mock(TemplateRenderer.class);
    private final TemplateChecksService service = new TemplateChecksService(renderer);

    private static TemplateCheck valid(int w, int h) {
        return new TemplateCheck(w, h, List.of(new TemplateField("title", 0, 0, 1, 1, "x", false),
                new TemplateField("logo", 0, 0, 1, 1, "y", true), new TemplateField("body", 0, 0, 1, 1, "z", false)), List.of());
    }

    @Test
    void theReportSplitsEditableAndFixedFields() {
        when(renderer.check("svg")).thenReturn(valid(1080, 1350));
        assertThat(service.check("svg")).isEqualTo(new TemplateChecks.Report(1080, 1350, List.of("title", "body"), List.of("logo"), List.of()));
    }

    @Test
    void theReportKeepsTheErrors() {
        when(renderer.check("svg")).thenReturn(new TemplateCheck(0, 0, List.of(), List.of("mal")));
        assertThat(service.check("svg").errors()).containsExactly("mal");
    }

    @Test
    void anInvalidTemplateHasNoPreviewAndShowsItsErrors() {
        when(renderer.check("svg")).thenReturn(new TemplateCheck(0, 0, List.of(), List.of("mal")));
        TemplateChecks.Preview p = service.preview("svg", 300);
        assertThat(p.png()).isNull();
        assertThat(p.warnings()).isEmpty();
        assertThat(p.errors()).containsExactly("mal");
    }

    @Test
    void thePreviewKeepsTheProportionAndReturnsAPng() throws Exception {
        when(renderer.check("svg")).thenReturn(valid(1000, 500));
        when(renderer.preview("svg", 200, 100)).thenReturn(new TemplateRender(new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB), List.of("aviso"), List.of()));
        TemplateChecks.Preview p = service.preview("svg", 200);
        assertThat(p.warnings()).containsExactly("aviso");
        assertThat(p.errors()).isEmpty();
        BufferedImage read = ImageIO.read(new ByteArrayInputStream(p.png()));
        assertThat(read.getWidth()).isEqualTo(200);
        assertThat(read.getHeight()).isEqualTo(100);
    }

    @Test
    void theHeightIsRoundedAndNeverBelowOnePixel() {
        when(renderer.check("svg")).thenReturn(valid(1000, 1));
        when(renderer.preview("svg", 10, 1)).thenReturn(new TemplateRender(new BufferedImage(10, 1, BufferedImage.TYPE_INT_RGB), List.of(), List.of()));
        service.preview("svg", 10);
        verify(renderer).preview("svg", 10, 1);
        when(renderer.check("svg2")).thenReturn(valid(3, 2));
        when(renderer.preview("svg2", 100, 67)).thenReturn(new TemplateRender(new BufferedImage(100, 67, BufferedImage.TYPE_INT_RGB), List.of(), List.of()));
        assertThat(service.preview("svg2", 100).png()).isNotNull();
    }

    @Test
    void aFailedRenderReturnsItsWarningsAndErrorsWithoutImage() {
        when(renderer.check("svg")).thenReturn(valid(100, 100));
        when(renderer.preview("svg", 50, 50)).thenReturn(new TemplateRender(null, List.of("w"), List.of("e")));
        TemplateChecks.Preview p = service.preview("svg", 50);
        assertThat(p.png()).isNull();
        assertThat(p.warnings()).containsExactly("w");
        assertThat(p.errors()).containsExactly("e");
    }
}
