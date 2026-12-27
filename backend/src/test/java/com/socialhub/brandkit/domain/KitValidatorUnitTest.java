package com.socialhub.brandkit.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Los límites exactos del validador del kit, con un motor de plantillas de mentira que devuelve lo que se le diga. */
class KitValidatorUnitTest {

    private TemplateCheckResult result = new TemplateCheckResult(1080, 1350, List.of("cita"), List.of(), List.of());
    private final KitValidator validator = new KitValidator(svg -> result);

    private static List<PaletteColor> palette(int n) {
        List<PaletteColor> colors = new ArrayList<>();
        for (int i = 0; i < n; i++) colors.add(new PaletteColor("c" + i, "#AABBCC"));
        return colors;
    }

    private static KitTemplate cita(String id, String name, String svg, ImageArea image) {
        return new KitTemplate(id, KitPiece.CITA, name, svg, image);
    }

    private static KitContent kit(List<PaletteColor> palette, String notes, List<KitTemplate> templates) {
        return new KitContent(palette, notes, templates);
    }

    private static KitContent ok(KitTemplate template) {
        return kit(palette(3), null, List.of(template));
    }

    private List<String> errors(KitTemplate template) {
        return validator.validate(ok(template));
    }

    @Test
    void aMinimalKitIsValid() {
        assertThat(errors(cita("cita-4x5", "Cita", "<svg/>", null))).isEmpty();
    }

    @Test
    void theNoteMayHaveExactlyTheMaximumLength() {
        var template = cita("a", "A", "<svg/>", null);
        assertThat(validator.validate(kit(palette(3), "x".repeat(KitValidator.MAX_NOTES), List.of(template)))).isEmpty();
        assertThat(validator.validate(kit(palette(3), "x".repeat(KitValidator.MAX_NOTES + 1), List.of(template))))
                .containsExactly("La nota para Raúl supera los 1000 caracteres.");
    }

    @Test
    void theTemplateCountMustBeBetweenOneAndTwelve() {
        List<KitTemplate> twelve = new ArrayList<>();
        for (int i = 0; i < 12; i++) twelve.add(cita("t" + i, "T", "<svg/>", null));
        assertThat(validator.validate(kit(palette(3), null, twelve))).isEmpty();
        twelve.add(cita("t12", "T", "<svg/>", null));
        assertThat(validator.validate(kit(palette(3), null, twelve))).containsExactly("El kit debe tener entre 1 y 12 plantillas (tiene 13).");
        assertThat(validator.validate(kit(palette(3), null, List.of()))).containsExactly("El kit debe tener entre 1 y 12 plantillas (tiene 0).");
    }

    @Test
    void aRepeatedTemplateIdIsReportedOnce() {
        var one = cita("igual", "A", "<svg/>", null);
        assertThat(validator.validate(kit(palette(3), null, List.of(one, one))))
                .containsExactly("El id de plantilla «igual» está repetido.");
    }

    @Test
    void thePaletteMustHaveBetweenThreeAndEightColors() {
        var t = List.of(cita("a", "A", "<svg/>", null));
        assertThat(validator.validate(kit(palette(3), null, t))).isEmpty();
        assertThat(validator.validate(kit(palette(8), null, t))).isEmpty();
        assertThat(validator.validate(kit(palette(2), null, t))).containsExactly("La paleta debe tener entre 3 y 8 colores (tiene 2).");
        assertThat(validator.validate(kit(palette(9), null, t))).containsExactly("La paleta debe tener entre 3 y 8 colores (tiene 9).");
    }

    @Test
    void aColorNameMayHaveUpToFortyCharactersAndMustNotBeBlank() {
        var t = List.of(cita("a", "A", "<svg/>", null));
        var colors = new ArrayList<>(palette(2));
        colors.add(new PaletteColor("n".repeat(40), "#AABBCC"));
        assertThat(validator.validate(kit(colors, null, t))).isEmpty();
        colors.set(2, new PaletteColor("n".repeat(41), "#AABBCC"));
        assertThat(validator.validate(kit(colors, null, t))).containsExactly("Cada color de la paleta necesita un nombre de hasta 40 caracteres.");
        colors.set(2, new PaletteColor("  ", "#AABBCC"));
        assertThat(validator.validate(kit(colors, null, t))).containsExactly("Cada color de la paleta necesita un nombre de hasta 40 caracteres.");
    }

    @Test
    void aColorMustBeSixHexDigits() {
        var t = List.of(cita("a", "A", "<svg/>", null));
        var colors = new ArrayList<>(palette(2));
        colors.add(new PaletteColor("Rojo", "#ABC"));
        assertThat(validator.validate(kit(colors, null, t)))
                .containsExactly("El color «Rojo» tiene un valor no válido («#ABC»): usa #RRGGBB.");
    }

    @Test
    void theTemplateIdMayHaveUpToFortyCharactersOfLowercaseDigitsAndHyphens() {
        assertThat(errors(cita("a".repeat(40), "A", "<svg/>", null))).isEmpty();
        assertThat(errors(cita("a".repeat(41), "A", "<svg/>", null))).singleElement().asString().contains("tiene un id no válido");
        assertThat(errors(cita("Mayúscula", "A", "<svg/>", null))).singleElement().asString().contains("tiene un id no válido");
        assertThat(errors(cita("-a", "A", "<svg/>", null))).singleElement().asString().contains("tiene un id no válido");
        assertThat(errors(cita("a-1-b", "A", "<svg/>", null))).isEmpty();
    }

    @Test
    void theTemplateNameMayHaveUpToEightyCharacters() {
        assertThat(errors(cita("a", "n".repeat(80), "<svg/>", null))).isEmpty();
        assertThat(errors(cita("a", "n".repeat(81), "<svg/>", null))).containsExactly("La plantilla «a» necesita un nombre de hasta 80 caracteres.");
        assertThat(errors(cita("a", " ", "<svg/>", null))).containsExactly("La plantilla «a» necesita un nombre de hasta 80 caracteres.");
    }

    @Test
    void anInactivePieceStopsTheCheckOfThatTemplate() {
        var template = new KitTemplate("a", KitPiece.MEME, "A", "<svg/>", null);
        assertThat(errors(template)).containsExactly(
                "La plantilla «a» es de la pieza «meme», que todavía no está activa (piezas activas: cita, cierre, historia).");
    }

    @Test
    void theSvgMayWeighExactlyTheMaximumInBytesNotCharacters() {
        String exact = "x".repeat(KitValidator.MAX_SVG_BYTES);
        assertThat(errors(cita("a", "A", exact, null))).isEmpty();
        assertThat(errors(cita("a", "A", exact + "x", null))).containsExactly("La plantilla «a» supera el máximo de 64 KB.");
        // 32.769 caracteres de dos bytes: pasan de 64 KB aunque no lo parezca por el número de caracteres
        assertThat(errors(cita("a", "A", "é".repeat(KitValidator.MAX_SVG_BYTES / 2 + 1), null)))
                .containsExactly("La plantilla «a» supera el máximo de 64 KB.");
    }

    @Test
    void theEngineErrorsAreReportedWithThePieceAndStopTheRest() {
        result = new TemplateCheckResult(1, 1, List.of(), List.of(), List.of("falla uno", "falla dos"));
        assertThat(errors(cita("a", "A", "<svg/>", null))).containsExactly(
                "La plantilla «a» (cita): falla uno", "La plantilla «a» (cita): falla dos");
    }

    @Test
    void aViewBoxOriginOtherThanZeroIsRejectedOnEitherAxis() {
        String x = "<svg viewBox=\"5 0 1080 1350\"/>";
        String y = "<svg viewBox='0 -3.5 1080 1350'/>";
        assertThat(errors(cita("a", "A", x, null))).singleElement().asString().contains("empieza en «5 0»");
        assertThat(errors(cita("a", "A", y, null))).singleElement().asString().contains("empieza en «0 -3.5»");
        assertThat(errors(cita("a", "A", "<svg viewBox=\"0 0 1080 1350\"/>", null))).isEmpty();
        assertThat(errors(cita("a", "A", "<svg viewBox=\"0.0 0e0 1080 1350\"/>", null))).isEmpty();
    }

    @Test
    void aRequiredFieldMissingOrFixedIsReported() {
        result = new TemplateCheckResult(1080, 1350, List.of(), List.of(), List.of());
        assertThat(errors(cita("a", "A", "<svg/>", null))).singleElement().asString()
                .contains("necesita el campo «campo-cita» (y su «caja-cita»)");
        result = new TemplateCheckResult(1080, 1350, List.of("cita"), List.of("cita"), List.of());
        assertThat(errors(cita("a", "A", "<svg/>", null))).singleElement().asString()
                .contains("tiene el campo «campo-cita» como fijo");
    }

    @Test
    void anUnknownFieldNamesTheOnesThePieceUsesWithAndWithoutOptionalOnes() {
        result = new TemplateCheckResult(1080, 1350, List.of("cita", "autor", "sobra"), List.of(), List.of());
        assertThat(errors(cita("a", "A", "<svg/>", null))).singleElement().asString()
                .contains("«campo-sobra», que esa pieza no usa. Campos de cita: cita y, opcional, autor. Un texto fijo");
        var cierre = new KitTemplate("c", KitPiece.CIERRE, "C", "<svg/>", new ImageArea(0, 0, 100, 100));
        result = new TemplateCheckResult(1080, 1350, List.of("titulo", "texto", "sobra"), List.of(), List.of());
        assertThat(errors(cierre)).singleElement().asString().contains("Campos de cierre: titulo, texto. Un texto fijo");
    }

    @Test
    void theCanvasMustMatchOneOfThePiecesRatios() {
        result = new TemplateCheckResult(1080, 1350, List.of("cita"), List.of(), List.of());
        assertThat(errors(cita("a", "A", "<svg/>", null))).isEmpty();
        result = new TemplateCheckResult(1080, 1920, List.of("cita"), List.of(), List.of());
        assertThat(errors(cita("a", "A", "<svg/>", null))).isEmpty();
        result = new TemplateCheckResult(1000, 1000, List.of("cita"), List.of(), List.of());
        assertThat(errors(cita("a", "A", "<svg/>", null))).singleElement().asString()
                .contains("mide 1000×1000").contains("4:5 o 9:16");
    }

    @Test
    void ratioMatchingAcceptsUpToOnePercentOffAndNoMore() {
        assertThat(KitPiece.Ratio.R4X5.matches(1080, 1350)).isTrue();
        assertThat(KitPiece.Ratio.R4X5.matches(1080, 1340)).isTrue();   // 0,75 % de diferencia
        assertThat(KitPiece.Ratio.R4X5.matches(1080, 1330)).isFalse();  // más del 1 %
        assertThat(KitPiece.Ratio.R9X16.matches(1000, 1778)).isTrue();
        assertThat(KitPiece.Ratio.R9X16.matches(1080, 1350)).isFalse();
    }

    @Test
    void aPieceThatRequiresImageNeedsIt() {
        var cierre = new KitTemplate("c", KitPiece.CIERRE, "C", "<svg/>", null);
        result = new TemplateCheckResult(1080, 1350, List.of("titulo", "texto"), List.of(), List.of());
        assertThat(errors(cierre)).singleElement().asString().contains("necesita «image»");
    }

    // ------------------------------------------------------------- zona de imagen (lienzo 1080×1350)

    private List<String> withImage(double x, double y, double w, double h) {
        return errors(cita("a", "A", "<svg/>", new ImageArea(x, y, w, h)));
    }

    @Test
    void anImageAreaMustHavePositiveSizeAndFiniteNumbers() {
        assertThat(withImage(0, 0, 1080, 1350)).isEmpty();
        assertThat(withImage(0, 0, 0.5, 0.5)).isEmpty();
        String bad = "La plantilla «a» tiene una zona de imagen con números no válidos (el ancho y el alto deben ser mayores que 0).";
        assertThat(withImage(0, 0, 0, 100)).containsExactly(bad);
        assertThat(withImage(0, 0, 100, 0)).containsExactly(bad);
        assertThat(withImage(0, 0, -5, 100)).containsExactly(bad);
        assertThat(withImage(Double.NaN, 0, 100, 100)).containsExactly(bad);
        assertThat(withImage(0, Double.POSITIVE_INFINITY, 100, 100)).containsExactly(bad);
        assertThat(withImage(0, 0, Double.NaN, 100)).containsExactly(bad);
        assertThat(withImage(0, 0, 100, Double.NaN)).containsExactly(bad);
    }

    @Test
    void anImageAreaMustStayInsideTheCanvasWithOneUnitOfSlack() {
        String out = "La plantilla «a» tiene la zona de imagen fuera del lienzo (1080×1350).";
        assertThat(withImage(0, 0, 1081, 1350)).isEmpty();
        assertThat(withImage(0, 0, 1081.5, 1350)).containsExactly(out);
        assertThat(withImage(0, 0, 1080, 1351)).isEmpty();
        assertThat(withImage(0, 0, 1080, 1351.5)).containsExactly(out);
        assertThat(withImage(100, 0, 981, 100)).isEmpty();
        assertThat(withImage(100, 0, 981.5, 100)).containsExactly(out);
        assertThat(withImage(0, 200, 100, 1151)).isEmpty();
        assertThat(withImage(0, 200, 100, 1151.5)).containsExactly(out);
        assertThat(withImage(-0.1, 0, 100, 100)).containsExactly(out);
        assertThat(withImage(0, -0.1, 100, 100)).containsExactly(out);
        assertThat(withImage(0, 0, 100, 100)).isEmpty();
    }
}
