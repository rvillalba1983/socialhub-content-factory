package com.socialhub.pieces.adapter.out.svg;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.pieces.domain.SvgRasterizer;
import java.awt.image.BufferedImage;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** El validador estricto y el pintado de {@link BatikSvgRasterizer}: límites exactos y píxeles que se esperan. */
class BatikSvgRasterizerUnitTest {

    private final BatikSvgRasterizer rasterizer = new BatikSvgRasterizer();

    private static final String NS = "xmlns=\"http://www.w3.org/2000/svg\"";
    private static final int RED = 0xFF0000;
    private static final int WHITE = 0xFFFFFF;

    private static int rgb(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) & 0xFFFFFF;
    }

    private static String svg(String body) {
        return "<svg " + NS + " viewBox=\"0 0 100 100\">" + body + "</svg>";
    }

    private static final String LEFT_HALF = "<rect x=\"0\" y=\"0\" width=\"50\" height=\"100\" fill=\"#FF0000\"/>";

    // ---------------------------------------------------------------- pintado

    @Test
    void paintsAtTheRequestedSizeAndScalesTheDrawing() {
        BufferedImage image = rasterizer.rasterize(svg(LEFT_HALF), 200, 300).orElseThrow();
        assertThat(image.getWidth()).isEqualTo(200);
        assertThat(image.getHeight()).isEqualTo(300);
        // El viewBox es cuadrado y el lienzo no: se rellena entero (slice), recortando los lados
        assertThat(rgb(image, 10, 10)).isEqualTo(RED);
        assertThat(rgb(image, 10, 150)).isEqualTo(RED);
        assertThat(rgb(image, 10, 290)).isEqualTo(RED);
        assertThat(rgb(image, 190, 150)).isEqualTo(WHITE);
    }

    @Test
    void theWidthAndHeightOfTheSvgAreIgnored() {
        String svg = "<svg " + NS + " width=\"10\" height=\"10\" viewBox=\"0 0 100 100\">" + LEFT_HALF + "</svg>";
        BufferedImage image = rasterizer.rasterize(svg, 200, 200).orElseThrow();
        assertThat(rgb(image, 90, 10)).isEqualTo(RED);
        assertThat(rgb(image, 90, 100)).isEqualTo(RED);
        assertThat(rgb(image, 90, 190)).isEqualTo(RED);
        assertThat(rgb(image, 110, 100)).isEqualTo(WHITE);
    }

    @Test
    void withoutAViewBoxTheDrawingIsInThePixelsOfTheRequestedSize() {
        String svg = "<svg " + NS + "><rect x=\"0\" y=\"0\" width=\"50\" height=\"50\" fill=\"#FF0000\"/></svg>";
        BufferedImage image = rasterizer.rasterize(svg, 100, 100).orElseThrow();
        assertThat(rgb(image, 25, 25)).isEqualTo(RED);
        assertThat(rgb(image, 75, 75)).isEqualTo(WHITE);
        BufferedImage bigger = rasterizer.rasterize(svg, 200, 200).orElseThrow();
        // El viewBox que se le pone es el del tamaño pedido: el dibujo no se escala
        assertThat(rgb(bigger, 45, 45)).isEqualTo(RED);
        assertThat(rgb(bigger, 60, 60)).isEqualTo(WHITE);
    }

    @Test
    void theOpaqueVersionIsRgbOnWhiteAndTheTransparentOneKeepsItsAlpha() {
        BufferedImage opaque = rasterizer.rasterize(svg(LEFT_HALF), 100, 100).orElseThrow();
        assertThat(opaque.getType()).isEqualTo(BufferedImage.TYPE_INT_RGB);
        assertThat(rgb(opaque, 75, 50)).isEqualTo(WHITE);
        BufferedImage transparent = rasterizer.rasterizeTransparent(svg(LEFT_HALF), 100, 100).orElseThrow();
        assertThat(transparent.getType()).isEqualTo(BufferedImage.TYPE_INT_ARGB);
        assertThat(transparent.getRGB(75, 50) >>> 24).isZero();
        assertThat(transparent.getRGB(25, 50) >>> 24).isEqualTo(255);
        assertThat(rgb(transparent, 25, 50)).isEqualTo(RED);
    }

    @Test
    void thePixelLimitIsExactAndNonPositiveSizesAreRefused() {
        String svg = svg(LEFT_HALF);
        assertThat(rasterizer.rasterize(svg, 1, 1)).isPresent();
        assertThat(rasterizer.rasterize(svg, 0, 100)).isEmpty();
        assertThat(rasterizer.rasterize(svg, 100, 0)).isEmpty();
        assertThat(rasterizer.rasterize(svg, -1, 100)).isEmpty();
        assertThat(rasterizer.rasterize(svg, 100, -1)).isEmpty();
        // 1080 × 1920 entra; un píxel más, no
        assertThat(rasterizer.rasterize(svg, 1080, 1920)).isPresent();
        assertThat(rasterizer.rasterize(svg, 1081, 1920)).isEmpty();
        assertThat(rasterizer.rasterize(svg, 1080, 1921)).isEmpty();
        // Un producto que desborda un int no entra tampoco
        assertThat(rasterizer.rasterize(svg, 100_000, 100_000)).isEmpty();
        assertThat(rasterizer.rasterizeTransparent(svg, 1081, 1920)).isEmpty();
    }

    // ---------------------------------------------------------------- validación

    @Test
    void theSizeLimitInCharactersIsExact() {
        String base = svg(LEFT_HALF);
        int max = SvgRasterizer.MAX_CHARS;
        String exact = base + " ".repeat(max - base.length());
        assertThat(rasterizer.isSafe(exact)).isTrue();
        assertThat(rasterizer.isSafe(exact + " ")).isFalse();
        assertThat(rasterizer.isSafe(null)).isFalse();
        assertThat(rasterizer.isSafe("  ")).isFalse();
    }

    private static String nested(int levels) {
        return "<g>".repeat(levels) + "<rect width=\"1\" height=\"1\"/>" + "</g>".repeat(levels);
    }

    @Test
    void theDepthLimitIsExact() {
        // El svg es el nivel 0: 23 <g> y el <rect> llegan al nivel 24, el máximo; un <g> más, no
        assertThat(rasterizer.isSafe(svg(nested(23)))).isTrue();
        assertThat(rasterizer.isSafe(svg(nested(24)))).isFalse();
    }

    @Test
    void theElementCountLimitIsExact() {
        // 1 <svg> + 1999 <rect> = 2000 elementos; uno más, no
        assertThat(rasterizer.isSafe(svg("<rect width=\"1\" height=\"1\"/>".repeat(1999)))).isTrue();
        assertThat(rasterizer.isSafe(svg("<rect width=\"1\" height=\"1\"/>".repeat(2000)))).isFalse();
    }

    @Test
    void onlySvgAndXlinkNamespacesMayBeDeclared() {
        assertThat(rasterizer.isSafe("<svg " + NS + " xmlns:xlink=\"http://www.w3.org/1999/xlink\" viewBox=\"0 0 1 1\"/>")).isTrue();
        assertThat(rasterizer.isSafe("<svg " + NS + " xmlns:otro=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 1 1\"/>")).isTrue();
        assertThat(rasterizer.isSafe("<svg " + NS + " xmlns:x=\"http://example.com/x\" viewBox=\"0 0 1 1\"/>")).isFalse();
    }

    @Test
    void attributesInAnotherNamespaceAreRefusedExceptXlinkHref() {
        String xlink = "xmlns:xlink=\"http://www.w3.org/1999/xlink\"";
        String gradient = "<defs><linearGradient id=\"a\"><stop offset=\"0\"/></linearGradient></defs>";
        assertThat(rasterizer.isSafe("<svg " + NS + " " + xlink + " viewBox=\"0 0 1 1\">" + gradient
                + "<linearGradient id=\"b\" xlink:href=\"#a\"/></svg>")).isTrue();
        // Otro atributo del espacio xlink
        assertThat(rasterizer.isSafe("<svg " + NS + " " + xlink + " viewBox=\"0 0 1 1\"><rect xlink:title=\"x\"/></svg>")).isFalse();
        // Un atributo del espacio de nombres del propio SVG con prefijo
        assertThat(rasterizer.isSafe("<svg " + NS + " xmlns:s=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 1 1\"><rect s:fill=\"red\"/></svg>"))
                .isFalse();
    }

    @Test
    void anAttributeOutsideTheAllowListOrWithAnUnsafeValueIsRefused() {
        assertThat(rasterizer.isSafe(svg("<rect width=\"1\" height=\"1\" onclick=\"x()\"/>"))).isFalse();
        assertThat(rasterizer.isSafe(svg("<rect width=\"1\" height=\"1\" style=\"fill:red\"/>"))).isFalse();
        assertThat(rasterizer.isSafe(svg("<rect width=\"1\" height=\"1\" fill=\"url(#g)\"/>"))).isTrue();
        assertThat(rasterizer.isSafe(svg("<rect width=\"1\" height=\"1\" fill=\"url( '#g' )\"/>"))).isTrue();
        assertThat(rasterizer.isSafe(svg("<rect width=\"1\" height=\"1\" fill=\"url(other.svg#g)\"/>"))).isFalse();
        assertThat(rasterizer.isSafe(svg("<rect width=\"1\" height=\"1\" fill=\"url(#g) url(x)\"/>"))).isFalse();
        assertThat(rasterizer.isSafe(svg("<rect width=\"1\" height=\"1\" fill=\"HTTP://x\"/>"))).isFalse();
        assertThat(rasterizer.isSafe(svg("<rect width=\"1\" height=\"1\" fill=\"JavaScript:x\"/>"))).isFalse();
        assertThat(rasterizer.isSafe(svg("<rect width=\"1\" height=\"1\" fill=\"a&amp;b\"/>"))).isFalse();
    }

    @Test
    void hrefMustBeAnInternalReferenceWithAName() {
        String xlink = "xmlns:xlink=\"http://www.w3.org/1999/xlink\"";
        String head = "<svg " + NS + " " + xlink + " viewBox=\"0 0 1 1\"><linearGradient id=\"a\"/><linearGradient id=\"b\" ";
        assertThat(rasterizer.isSafe(head + "href=\"#a.b-1\"/></svg>")).isTrue();
        assertThat(rasterizer.isSafe(head + "href=\"#\"/></svg>")).isFalse();
        assertThat(rasterizer.isSafe(head + "href=\"a\"/></svg>")).isFalse();
        assertThat(rasterizer.isSafe(head + "href=\"#a b\"/></svg>")).isFalse();
        assertThat(rasterizer.isSafe(head + "href=\"https://x\"/></svg>")).isFalse();
    }

    @Test
    void textContentIsCheckedAndCommentsAreAllowedButNotOtherNodes() {
        assertThat(rasterizer.isSafe(svg("<text>Hola</text>"))).isTrue();
        assertThat(rasterizer.isSafe(svg("<text>https://x</text>"))).isFalse();
        assertThat(rasterizer.isSafe(svg("<text><![CDATA[javascript:x]]></text>"))).isFalse();
        assertThat(rasterizer.isSafe(svg("<!-- nota --><rect width=\"1\" height=\"1\"/>"))).isTrue();
        assertThat(rasterizer.isSafe(svg("<?pi x?><rect width=\"1\" height=\"1\"/>"))).isFalse();
        assertThat(rasterizer.isSafe(svg("<script>x</script>"))).isFalse();
        assertThat(rasterizer.isSafe(svg("<rect width=\"1\" height=\"1\"/><image/>"))).isFalse();
        assertThat(rasterizer.isSafe("<html xmlns=\"http://www.w3.org/1999/xhtml\"/>")).isFalse();
        assertThat(rasterizer.isSafe("<svg xmlns=\"http://www.w3.org/2000/svg\"><g xmlns=\"http://example.com\"/></svg>")).isFalse();
    }

    @Test
    void anUnsafeSvgIsNeverPainted() {
        Optional<BufferedImage> none = rasterizer.rasterize(svg("<script>x</script>"), 10, 10);
        assertThat(none).isEmpty();
        assertThat(rasterizer.rasterizeTransparent("no es xml", 10, 10)).isEmpty();
    }
}
