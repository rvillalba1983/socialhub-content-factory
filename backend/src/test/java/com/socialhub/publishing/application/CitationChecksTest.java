package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.domain.Citation;
import com.socialhub.publishing.domain.DocumentReader;
import com.socialhub.publishing.domain.DocumentReading;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Comprobar citas sin Spring: documentos reales en una carpeta temporal y un lector de documentos en memoria. */
class CitationChecksTest {

    private static final long DATE = 1_700_000_000_000L;

    /** Réplica en memoria del lector: devuelve lo que se le prepara para cada nombre de archivo y cuenta las lecturas. */
    static final class Reader implements DocumentReader {
        final Map<String, DocumentReading> byName = new HashMap<>();
        int reads;

        @Override
        public DocumentReading read(Path file) {
            reads++;
            return byName.getOrDefault(file.getFileName().toString(), DocumentReading.unreadable("sin lector para este archivo"));
        }
    }

    @TempDir
    Path dir;

    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final Reader reader = new Reader();
    private final CitationChecks checks = new CitationChecks(promotions, reader);

    /** La carpeta de la promoción, con su ruta real, tal como la ve el servicio. */
    private Path promotionFolder() throws IOException {
        Path root = Files.createDirectories(dir.resolve("promo")).toRealPath();
        when(promotions.driveFolders("promo")).thenReturn(List.of(root.toString()));
        return root;
    }

    private CitationChecks.Result checkOne(Citation citation) {
        return checks.check("promo", List.of(citation)).getFirst();
    }

    @Test
    void aCitationFoundInAPdfSaysThePage() throws IOException {
        Files.writeString(promotionFolder().resolve("libro.pdf"), "");
        reader.byName.put("libro.pdf", new DocumentReading(true, "página", List.of("primera hoja", "aquí dice la cita exacta"), null));

        CitationChecks.Result r = checkOne(new Citation("dice la cita exacta", "libro.pdf", null));

        assertThat(r.ok()).isTrue();
        assertThat(r.message()).isEqualTo("Cita verificada en «libro.pdf», página 2.");
    }

    @Test
    void aCitationFoundInATextFileSaysTheLine() throws IOException {
        Files.writeString(promotionFolder().resolve("notas.txt"), "uno\ndos cita\ntres");
        reader.byName.put("notas.txt", new DocumentReading(true, "línea", List.of("uno\ndos cita\ntres"), null));

        CitationChecks.Result r = checkOne(new Citation("dos cita", "notas.txt", null));

        assertThat(r.ok()).isTrue();
        assertThat(r.message()).isEqualTo("Cita verificada en «notas.txt», línea 2.");
    }

    @Test
    void aCitationSplitAtALineEndHyphenIsVerifiedWithoutALineNumber() throws IOException {
        Files.writeString(promotionFolder().resolve("carta.txt"), "x");
        reader.byName.put("carta.txt", new DocumentReading(true, "línea", List.of("el texto dice pala-\nbra aquí"), null));

        CitationChecks.Result r = checkOne(new Citation("palabra aquí", "carta.txt", null));

        assertThat(r.ok()).isTrue();
        assertThat(r.message()).isEqualTo("Cita verificada en «carta.txt», en el texto.");
    }

    @Test
    void anUnreadableDocumentSaysWhereToCheckAndWhy() throws IOException {
        Files.writeString(promotionFolder().resolve("escaneado.pdf"), "");
        reader.byName.put("escaneado.pdf", DocumentReading.unreadable("PDF escaneado sin texto"));

        CitationChecks.Result r = checkOne(new Citation("texto", "escaneado.pdf", " pág. 3 "));

        assertThat(r.ok()).isFalse();
        assertThat(r.message()).isEqualTo(
                "Sin verificar: comprueba la cita en escaneado.pdf, pág. 3 «texto» (PDF escaneado sin texto).");
    }

    @Test
    void anUnreadableDocumentWithoutALocationSaysSo() throws IOException {
        Files.writeString(promotionFolder().resolve("escaneado.pdf"), "");
        reader.byName.put("escaneado.pdf", DocumentReading.unreadable("PDF escaneado sin texto"));

        CitationChecks.Result r = checkOne(new Citation("texto", "escaneado.pdf", "   "));

        assertThat(r.message()).isEqualTo(
                "Sin verificar: comprueba la cita en escaneado.pdf, ubicación no indicada «texto» (PDF escaneado sin texto).");
    }

    @Test
    void aCitationThatIsNotLiteralInTheDocumentIsNotVerified() throws IOException {
        Files.writeString(promotionFolder().resolve("doc.txt"), "x");
        reader.byName.put("doc.txt", new DocumentReading(true, "línea", List.of("otra cosa"), null));

        CitationChecks.Result r = checkOne(new Citation("no está", "doc.txt", null));

        assertThat(r.ok()).isFalse();
        assertThat(r.message()).isEqualTo("Cita no encontrada en el documento «doc.txt» «no está». "
                + "Corrige la cita para que sea literal o pide a Claude otro fragmento.");
    }

    @Test
    void aQuoteOfNinetyCharactersIsKeptWholeAndALongerOneIsCutWithAnEllipsis() throws IOException {
        Files.writeString(promotionFolder().resolve("doc.txt"), "x");
        reader.byName.put("doc.txt", new DocumentReading(true, "línea", List.of("otra cosa"), null));
        String justFits = "a".repeat(90);
        String tooLong = "b".repeat(91);

        List<CitationChecks.Result> rs = checks.check("promo",
                List.of(new Citation(justFits, "doc.txt", null), new Citation(tooLong, "doc.txt", null)));

        assertThat(rs.get(0).message()).contains("«" + justFits + "»");
        assertThat(rs.get(1).message()).contains("«" + "b".repeat(89) + "…»");
    }

    @Test
    void aQuoteKeepsOneSpaceBetweenItsWords() throws IOException {
        promotionFolder();

        CitationChecks.Result r = checkOne(new Citation("  a \n  b  ", "no-existe.txt", null));

        assertThat(r.message()).contains("«a b»");
    }

    @Test
    void theKeyIgnoresSpacingButNotTheFile() throws IOException {
        promotionFolder();

        List<CitationChecks.Result> rs = checks.check("promo", List.of(
                new Citation("Hola  mundo", "a.txt", null),
                new Citation("Hola mundo", "a.txt", null),
                new Citation("Hola mundo", "b.txt", null)));

        assertThat(rs.get(0).key()).matches("CITATION:[0-9a-f]{8}");
        assertThat(rs.get(1).key()).isEqualTo(rs.get(0).key());
        assertThat(rs.get(2).key()).isNotEqualTo(rs.get(0).key());
    }

    @Test
    void aFileOutsideThePromotionFoldersIsNotVerified() throws IOException {
        promotionFolder();
        Files.writeString(dir.resolve("fuera.txt"), "cita");

        CitationChecks.Result r = checkOne(new Citation("cita", "../fuera.txt", null));

        assertThat(r.ok()).isFalse();
        assertThat(r.message()).isEqualTo("Cita sin verificar «cita»: «../fuera.txt» no está en las carpetas de la promoción. "
                + "Pide a Claude otra cita de un documento de la promoción.");
    }

    @Test
    void aFileThatDoesNotExistInTheFoldersIsReportedAsMissing() throws IOException {
        promotionFolder();

        CitationChecks.Result r = checkOne(new Citation("cita", "no-existe.txt", null));

        assertThat(r.ok()).isFalse();
        assertThat(r.message()).isEqualTo("Cita no encontrada en el documento «cita»: no existe «no-existe.txt» "
                + "en las carpetas de la promoción (¿Drive sin sincronizar?).");
    }

    @Test
    void aFileNameWithANulCharacterIsMissing() throws IOException {
        promotionFolder();

        CitationChecks.Result r = checkOne(new Citation("cita", "a\u0000.txt", null));

        assertThat(r.ok()).isFalse();
        assertThat(r.message()).startsWith("Cita no encontrada en el documento «cita»: no existe «a\u0000.txt»");
    }

    @Test
    void aFolderWithTheNameOfTheDocumentDoesNotCount() throws IOException {
        Files.createDirectories(promotionFolder().resolve("carpeta"));

        CitationChecks.Result r = checkOne(new Citation("cita", "carpeta", null));

        assertThat(r.ok()).isFalse();
        assertThat(r.message()).startsWith("Cita no encontrada en el documento «cita»: no existe «carpeta»");
    }

    @Test
    void anAbsolutePathInsideTheFoldersIsVerifiedAndOneOutsideIsNot() throws IOException {
        Path root = promotionFolder();
        Path inside = Files.writeString(root.resolve("absoluto.txt"), "dato");
        reader.byName.put("absoluto.txt", new DocumentReading(true, "línea", List.of("dato"), null));
        Path outside = Files.writeString(dir.resolve("fuera-absoluto.txt"), "dato");

        assertThat(checkOne(new Citation("dato", inside.toString(), null)).message())
                .isEqualTo("Cita verificada en «absoluto.txt», línea 1.");
        assertThat(checkOne(new Citation("dato", outside.toString(), null)).message())
                .startsWith("Cita sin verificar «dato»: «" + outside + "» no está en las carpetas");
    }

    @Test
    void foldersThatAreMissingInvalidOrFilesAreIgnored() throws IOException {
        Path root = Files.createDirectories(dir.resolve("promo")).toRealPath();
        Path notAFolder = Files.writeString(dir.resolve("no-carpeta.txt"), "x");
        when(promotions.driveFolders("promo")).thenReturn(List.of(
                dir.resolve("sin-sincronizar").toString(), "mala\u0000ruta", notAFolder.toString(), root.toString()));
        Files.writeString(root.resolve("ok.txt"), "x");
        reader.byName.put("ok.txt", new DocumentReading(true, "línea", List.of("dato"), null));

        assertThat(checkOne(new Citation("dato", "ok.txt", null)).message())
                .isEqualTo("Cita verificada en «ok.txt», línea 1.");
        assertThat(checkOne(new Citation("dato", notAFolder.toString(), null)).message())
                .startsWith("Cita sin verificar «dato»: «" + notAFolder + "» no está en las carpetas");
    }

    @Test
    void aPromotionWithoutFoldersFindsNothing() {
        when(promotions.driveFolders("promo")).thenReturn(List.of());

        assertThat(checkOne(new Citation("dato", "ok.txt", null)).message())
                .startsWith("Cita no encontrada en el documento «dato»: no existe «ok.txt»");
    }

    @Test
    void aDocumentIsReadOnceForTheCitationsOfTheSameCheckAndAgainOnlyWhenItChanges() throws IOException {
        Path doc = Files.writeString(promotionFolder().resolve("cache.txt"), "uno");
        Files.setLastModifiedTime(doc, FileTime.fromMillis(DATE));
        reader.byName.put("cache.txt", new DocumentReading(true, "línea", List.of("uno"), null));

        checks.check("promo", List.of(new Citation("uno", "cache.txt", null), new Citation("uno", "cache.txt", null)));
        assertThat(reader.reads).isEqualTo(1);

        checkOne(new Citation("uno", "cache.txt", null));
        assertThat(reader.reads).isEqualTo(1);

        // Mismo tamaño, fecha distinta: se vuelve a leer.
        Files.writeString(doc, "dos");
        Files.setLastModifiedTime(doc, FileTime.fromMillis(DATE + 1000));
        checkOne(new Citation("uno", "cache.txt", null));
        assertThat(reader.reads).isEqualTo(2);

        // Fecha igual, tamaño distinto: también se vuelve a leer.
        Files.writeString(doc, "cuatro");
        Files.setLastModifiedTime(doc, FileTime.fromMillis(DATE + 1000));
        checkOne(new Citation("uno", "cache.txt", null));
        assertThat(reader.reads).isEqualTo(3);
    }

    @Test
    void theCacheKeepsTheSixteenDocumentsUsedLastAndDropsTheLeastRecentlyUsed() throws IOException {
        Path root = promotionFolder();
        for (int i = 0; i < 17; i++) Files.writeString(root.resolve("f" + i + ".txt"), "x" + i);

        for (int i = 0; i < 16; i++) checkOne(new Citation("x", "f" + i + ".txt", null));
        assertThat(reader.reads).isEqualTo(16);

        // f0 se usa otra vez y pasa a ser el más reciente: al llegar f16 se descarta f1, no f0.
        checkOne(new Citation("x", "f0.txt", null));
        checkOne(new Citation("x", "f16.txt", null));
        assertThat(reader.reads).isEqualTo(17);

        checkOne(new Citation("x", "f0.txt", null));
        assertThat(reader.reads).isEqualTo(17);

        checkOne(new Citation("x", "f1.txt", null));
        assertThat(reader.reads).isEqualTo(18);
    }
}
