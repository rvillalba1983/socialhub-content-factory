package com.socialhub.pieces.adapter.out.svg;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.pieces.domain.TemplateCheck;
import com.socialhub.pieces.domain.TemplateRender;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Los límites exactos de lo que acepta la revisión de plantillas: un valor justo dentro y uno justo fuera. */
class SvgTemplateRendererBoundariesUnitTest {

    private final SvgTemplateRenderer renderer = new SvgTemplateRenderer(new BatikSvgRasterizer());

    private static final String NS = "xmlns=\"http://www.w3.org/2000/svg\"";

    /** Plantilla con un campo; {@code vb} es el viewBox, {@code box} «x y width height» y {@code attrs} van al texto. */
    private static String template(String vb, String box, String attrs) {
        String[] b = box.split(" ");
        return "<svg " + NS + " viewBox=\"" + vb + "\"><rect id=\"caja-t\" x=\"" + b[0] + "\" y=\"" + b[1] + "\" width=\"" + b[2]
                + "\" height=\"" + b[3] + "\" fill=\"none\"/><text id=\"campo-t\" font-family=\"Fira Sans\" font-size=\"80\" fill=\"#FFFFFF\" "
                + attrs + ">Ej</text></svg>";
    }

    private boolean valid(String svg) {
        return renderer.check(svg).valid();
    }

    private String errors(String svg) {
        return String.join(" | ", renderer.check(svg).errors());
    }

    @ParameterizedTest(name = "viewBox {0} → válido={1}")
    @CsvSource({
            "'4000 0 1000 1000', true", "'4001 0 1000 1000', false", "'-4000 0 1000 1000', true", "'-4001 0 1000 1000', false",
            "'0 4000 1000 1000', true", "'0 4001 1000 1000', false", "'0 -4000 1000 1000', true", "'0 -4001 1000 1000', false",
            "'0 0 100 100', true", "'0 0 99 100', false", "'0 0 100 99', false", "'0 0 4000 4000', true", "'0 0 4001 4000', false",
            "'0 0 4000 4001', false"})
    void theViewBoxHasLimitsOnOriginAndSize(String vb, boolean ok) {
        // La caja cabe siempre: se pone dentro del lienzo, que cambia de sitio con el viewBox
        String[] p = vb.split(" ");
        String box = (Double.parseDouble(p[0]) + 10) + " " + (Double.parseDouble(p[1]) + 10) + " 80 80";
        String svg = template(vb, box, "data-tamano-min=\"20\" data-interlineado=\"1\"");
        assertThat(valid(svg)).as(errors(svg)).isEqualTo(ok);
    }

    @Test
    void aViewBoxWithANumberTooBigToBeFiniteIsRejected() {
        String huge = "9".repeat(400);
        assertThat(errors(template("0 0 " + huge + " 100", "10 10 80 80", ""))).contains("4 números normales");
    }

    @Test
    void aViewBoxWithoutFourNumbersIsRejected() {
        assertThat(errors(template("0 0 100", "10 10 80 80", ""))).contains("4 números");
        assertThat(errors(template("0 0 100 100 5", "10 10 80 80", ""))).contains("4 números");
        assertThat(errors(template("0 0 100 uno", "10 10 80 80", ""))).contains("4 números");
        assertThat(errors("<svg " + NS + "/>")).contains("Falta el atributo viewBox");
    }

    @ParameterizedTest(name = "caja {0} en lienzo {1} → válida={2}")
    @CsvSource(delimiter = ';', value = {
            "-1 -1 100 100; '0 0 1000 1000'; true", "-2 0 100 100; '0 0 1000 1000'; false", "0 -2 100 100; '0 0 1000 1000'; false",
            "0 0 1001 100; '0 0 1000 1000'; true", "0 0 1002 100; '0 0 1000 1000'; false",
            "0 0 100 1001; '0 0 1000 1000'; true", "0 0 100 1002; '0 0 1000 1000'; false",
            "99 99 100 100; '100 100 200 200'; true", "98 100 100 100; '100 100 200 200'; false", "100 98 100 100; '100 100 200 200'; false",
            "201 100 100 100; '100 100 200 200'; true", "202 100 100 100; '100 100 200 200'; false",
            "100 201 100 100; '100 100 200 200'; true", "100 202 100 100; '100 100 200 200'; false"})
    void theBoxMayOverhangTheCanvasByOneUnitAtMost(String box, String vb, boolean ok) {
        String svg = template(vb, box, "data-tamano-min=\"20\" data-interlineado=\"1\"");
        assertThat(valid(svg)).as(errors(svg)).isEqualTo(ok);
        if (!ok) assertThat(errors(svg)).contains("no cabe dentro del lienzo");
    }

    @Test
    void aBoxWithoutSizeIsRejected() {
        assertThat(errors(template("0 0 1000 1000", "10 10 0 100", ""))).contains("mayores que 0");
        assertThat(errors(template("0 0 1000 1000", "10 10 100 0", ""))).contains("mayores que 0");
        assertThat(errors(template("0 0 1000 1000", "10 10 -5 100", ""))).contains("mayores que 0");
        assertThat(errors(template("0 0 1000 1000", "10 10 cien 100", ""))).contains("numéricos y sin unidades");
        assertThat(errors(template("0 0 1000 1000", "10 10 " + "9".repeat(400) + " 100", ""))).contains("demasiado grande");
    }

    @ParameterizedTest(name = "atributo {0}={1} → válido={2}")
    @CsvSource({
            "letter-spacing, -5, true", "letter-spacing, -5.1, false", "letter-spacing, 40, true", "letter-spacing, 40.1, false",
            "data-interlineado, 0.8, true", "data-interlineado, 0.79, false", "data-interlineado, 2.5, true", "data-interlineado, 2.51, false",
            "data-lineas-max, 1, true", "data-lineas-max, 0, false", "data-lineas-max, 30, true", "data-lineas-max, 31, false",
            "data-lineas-max, 2.5, false", "data-tamano-min, 8, true", "data-tamano-min, 7.9, false", "data-tamano-min, 80, true",
            "data-tamano-min, 80.1, false", "letter-spacing, 5px, false"})
    void numericAttributesHaveExactRanges(String name, String value, boolean ok) {
        String svg = template("0 0 1000 1000", "10 10 500 500", name + "=\"" + value + "\"");
        assertThat(valid(svg)).as(errors(svg)).isEqualTo(ok);
    }

    @Test
    void theBoxMustFitTheLineHeightTimesTheMinimumSize() {
        // interlineado 1,5 × tamaño mínimo 20 = 30 de alto mínimo; y 20 de ancho mínimo
        String attrs = "data-tamano-min=\"20\" data-interlineado=\"1.5\"";
        assertThat(valid(template("0 0 1000 1000", "10 10 20 30", attrs))).isTrue();
        assertThat(errors(template("0 0 1000 1000", "10 10 20 29", attrs))).contains("caja demasiado pequeña").contains("(30)");
        assertThat(errors(template("0 0 1000 1000", "10 10 19 30", attrs))).contains("caja demasiado pequeña").contains("(20)");
        // El interlineado máximo (2,5) se tiene en cuenta: 2,5 × 20 = 50
        String tall = "data-tamano-min=\"20\" data-interlineado=\"2.5\"";
        assertThat(valid(template("0 0 1000 1000", "10 10 20 50", tall))).isTrue();
        assertThat(valid(template("0 0 1000 1000", "10 10 20 49", tall))).isFalse();
    }

    @Test
    void theDefaultMinimumSizeIsHalfTheFontSizeAndAtLeast12() {
        // font-size 80 → mínimo por defecto 40 (alto mínimo 48 con interlineado 1,2, ancho mínimo 40)
        assertThat(valid(template("0 0 1000 1000", "10 10 40 48", ""))).isTrue();
        assertThat(valid(template("0 0 1000 1000", "10 10 39 48", ""))).isFalse();
        assertThat(valid(template("0 0 1000 1000", "10 10 40 47", ""))).isFalse();
        // Con 20 de tamaño: mitad = 10, pero nunca menos de 12
        String small = "<svg " + NS + " viewBox=\"0 0 1000 1000\"><rect id=\"caja-t\" x=\"10\" y=\"10\" width=\"%s\" height=\"%s\" fill=\"none\"/>"
                + "<text id=\"campo-t\" font-family=\"Fira Sans\" font-size=\"20\" fill=\"#FFFFFF\">Ej</text></svg>";
        assertThat(valid(small.formatted("12", "14.4"))).isTrue();
        assertThat(valid(small.formatted("11", "14.4"))).isFalse();
    }

    @Test
    void textsMustBeDirectChildrenWithACampoId() {
        String nested = "<svg " + NS + " viewBox=\"0 0 1000 1000\"><g><text id=\"campo-t\" font-family=\"Fira Sans\" font-size=\"80\" fill=\"#FFFFFF\">Ej</text></g></svg>";
        assertThat(errors(nested)).contains("dentro de otro elemento").contains("«campo-t»");
        String noId = "<svg " + NS + " viewBox=\"0 0 1000 1000\"><text id=\"titulo\" font-family=\"Fira Sans\" font-size=\"80\" fill=\"#FFFFFF\">Ej</text></svg>";
        assertThat(errors(noId)).contains("sin id «campo-nombre»").contains("(tiene «titulo»)");
        String anonymous = "<svg " + NS + " viewBox=\"0 0 1000 1000\"><text font-family=\"Fira Sans\" font-size=\"80\" fill=\"#FFFFFF\">Ej</text></svg>";
        assertThat(errors(anonymous)).contains("sin id «campo-nombre»").doesNotContain("(tiene");
    }

    @Test
    void aTemplateMayHaveFortyFieldsButNotFortyOne() {
        assertThat(errors(manyFields(41))).contains("más de 40 campos de texto");
        assertThat(errors(manyFields(40))).doesNotContain("más de 40 campos");
    }

    private static String manyFields(int n) {
        String texts = IntStream.range(0, n).mapToObj(i -> "<text id=\"campo-t" + i + "\" font-family=\"Fira Sans\" font-size=\"80\" fill=\"#FFFFFF\">E</text>")
                .collect(Collectors.joining());
        return "<svg " + NS + " viewBox=\"0 0 1000 1000\">" + texts + "</svg>";
    }

    @Test
    void theTemplateSizeLimitIsExact() {
        String base = template("0 0 1000 1000", "10 10 500 500", "");
        int max = com.socialhub.pieces.domain.SvgRasterizer.MAX_CHARS;
        String exact = base + " ".repeat(max - base.length());
        assertThat(exact).hasSize(max);
        assertThat(errors(exact)).doesNotContain("supera el máximo");
        assertThat(errors(exact + " ")).contains("supera el máximo de 64 KB");
    }

    @Test
    void theRequestedSizeMustKeepTheTemplateRatioWithinOnePercent() {
        String svg = template("0 0 100 100", "10 10 50 50", "data-tamano-min=\"20\" data-interlineado=\"1\"");
        assertThat(renderer.render(svg, Map.of("t", "x"), 100, 101).errors()).isEmpty();
        assertThat(renderer.render(svg, Map.of("t", "x"), 201, 200).errors()).isEmpty();
        TemplateRender far = renderer.render(svg, Map.of("t", "x"), 100, 102);
        assertThat(far.ok()).isFalse();
        assertThat(far.errors()).singleElement().asString().contains("(100×102)").contains("(100×100)");
        assertThat(renderer.render(svg, Map.of("t", "x"), 0, 100).errors()).hasSize(1);
        assertThat(renderer.render(svg, Map.of("t", "x"), 100, 0).errors()).hasSize(1);
        assertThat(renderer.render(svg, Map.of("t", "x"), -100, -100).errors()).hasSize(1);
    }

    @Test
    void theRatioMessageShowsDecimalsOnlyWhenThereAreSome() {
        String svg = template("0 0 100.5 200", "10 10 50 50", "data-tamano-min=\"20\" data-interlineado=\"1\"");
        assertThat(renderer.render(svg, Map.of("t", "x"), 100, 100).errors()).singleElement().asString().contains("(100.5×200)");
    }

    @Test
    void unknownTextsAreIgnoredWithAWarningListingAtMostTenOfThem() {
        String svg = template("0 0 100 100", "10 10 50 50", "data-tamano-min=\"20\" data-interlineado=\"1\"");
        Map<String, String> ten = IntStream.range(0, 10).boxed().collect(Collectors.toMap(i -> "k" + i, i -> "x"));
        ten = new java.util.HashMap<>(ten);
        ten.put("t", "x");
        TemplateRender some = renderer.render(svg, ten, 100, 100);
        assertThat(some.warnings()).hasSize(10).noneMatch(w -> w.startsWith("Hay "));
        Map<String, String> eleven = new java.util.HashMap<>(ten);
        eleven.put("k10", "x");
        TemplateRender more = renderer.render(svg, eleven, 100, 100);
        assertThat(more.warnings()).hasSize(11).last().isEqualTo("Hay 1 textos más para campos que la plantilla no tiene; se ignoran.");
    }

    @Test
    void aLongUnknownKeyIsCutAtFortyCharacters() {
        String svg = template("0 0 100 100", "10 10 50 50", "data-tamano-min=\"20\" data-interlineado=\"1\"");
        String forty = "a".repeat(40);
        String forty1 = "b".repeat(41);
        TemplateRender r = renderer.render(svg, Map.of("t", "x", forty, "x", forty1, "x"), 100, 100);
        assertThat(r.warnings()).anyMatch(w -> w.contains("«" + forty + "»"))
                .anyMatch(w -> w.contains("«" + "b".repeat(40) + "…»"));
    }

    @Test
    void checkReturnsTheCanvasSizeAndTheFields() {
        TemplateCheck check = renderer.check(template("0 0 1080 1350", "10 10 500 500", ""));
        assertThat(check.valid()).isTrue();
        assertThat(check.width()).isEqualTo(1080);
        assertThat(check.height()).isEqualTo(1350);
        assertThat(check.fields()).singleElement().satisfies(f -> assertThat(f.name()).isEqualTo("t"));
    }

    private static java.awt.Rectangle ink(java.awt.image.BufferedImage image) {
        int minX = Integer.MAX_VALUE, maxX = -1, minY = Integer.MAX_VALUE, maxY = -1;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getRGB(x, y) & 0xFFFFFF) != 0) {
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
            }
        }
        return maxX < 0 ? null : new java.awt.Rectangle(minX, minY, maxX - minX + 1, maxY - minY + 1);
    }

    private static String onBlack(String vb, String box, String textAttrs, String fill) {
        String[] b = box.split(" ");
        return "<svg " + NS + " viewBox=\"" + vb + "\"><rect x=\"-4000\" y=\"-4000\" width=\"9000\" height=\"9000\" fill=\"#000000\"/><rect id=\"caja-t\" x=\"" + b[0] + "\" y=\"" + b[1] + "\" width=\"" + b[2]
                + "\" height=\"" + b[3] + "\" fill=\"none\"/><text id=\"campo-t\" font-family=\"Fira Sans\" font-size=\"60\" fill=\""
                + fill + "\" " + textAttrs + ">HHH</text></svg>";
    }

    @Test
    void theShortColorFormIsExpandedDigitByDigit() {
        TemplateRender red = renderer.render(onBlack("0 0 1000 1000", "100 100 600 300", "", "#F00"), Map.of("t", "HHH"), 1000, 1000);
        assertThat(red.errors()).isEmpty();
        java.awt.image.BufferedImage image = red.image();
        boolean found = false;
        for (int y = 100; y < 400 && !found; y++) {
            for (int x = 100; x < 700 && !found; x++) {
                int rgb = image.getRGB(x, y) & 0xFFFFFF;
                found = (rgb >> 16) > 200 && ((rgb >> 8) & 0xFF) < 60 && (rgb & 0xFF) < 60;
            }
        }
        assertThat(found).as("hay tinta roja").isTrue();
    }

    @Test
    void theTextFollowsTheViewBoxOrigin() {
        TemplateRender r = renderer.render(onBlack("500 500 1000 1000", "600 600 600 300", "", "#FFFFFF"), Map.of("t", "HHH"), 1000, 1000);
        assertThat(r.errors()).isEmpty();
        java.awt.Rectangle ink = ink(r.image());
        assertThat(ink).isNotNull();
        // La caja está en (100,100) del lienzo ya pintado, no en (600,600)
        assertThat(ink.x).isBetween(95, 140);
        assertThat(ink.y).isBetween(95, 400);
    }

    @Test
    void theLineHeightMovesTheTextInsideItsBox() {
        String low = onBlack("0 0 1000 1000", "100 100 600 600", "data-interlineado=\"0.8\" data-vertical=\"arriba\"", "#FFFFFF");
        String high = onBlack("0 0 1000 1000", "100 100 600 600", "data-interlineado=\"2.5\" data-vertical=\"arriba\"", "#FFFFFF");
        java.awt.Rectangle a = ink(renderer.render(low, Map.of("t", "HHH"), 1000, 1000).image());
        java.awt.Rectangle b = ink(renderer.render(high, Map.of("t", "HHH"), 1000, 1000).image());
        assertThat(a).isNotNull();
        assertThat(b).isNotNull();
        // Con más interlineado la línea queda más abajo dentro de la caja
        assertThat(b.y).isGreaterThan(a.y + 40);
    }

    @Test
    void theRatioToleranceUsesTheTemplateRatioOnANonSquareCanvas() {
        String svg = template("0 0 1080 1350", "10 10 500 500", "data-tamano-min=\"20\" data-interlineado=\"1\"");
        assertThat(renderer.render(svg, Map.of("t", "x"), 1080, 1350).errors()).isEmpty();
        assertThat(renderer.render(svg, Map.of("t", "x"), 1080, 1367).errors()).hasSize(1);
        assertThat(renderer.render(svg, Map.of("t", "x"), 1080, 1360).errors()).isEmpty();
    }

    @Test
    void anInvalidFieldReportsOneErrorNotTwo() {
        assertThat(renderer.check(template("0 0 1000 1000", "10 10 0 100", "")).errors()).hasSize(1);
        assertThat(renderer.check(template("0 0 1000 1000", "10 10 100 100", "font-size=\"abc\"")).errors()).hasSize(1);
    }
}
