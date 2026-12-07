package com.socialhub.publishing.adapter.out.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.socialhub.publishing.domain.DocumentReading;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileDocumentReaderTest {

    @TempDir Path dir;
    private final FileDocumentReader reader = new FileDocumentReader();

    @Test
    void readsWordParagraphsAndTableCellsInOrder() throws Exception {
        Path docx = dir.resolve("c.docx");
        try (XWPFDocument doc = new XWPFDocument()) {
            doc.createParagraph().createRun().setText("Primer verso");
            XWPFTable table = doc.createTable(1, 1);
            table.getRow(0).getCell(0).setText("Verso en tabla");
            try (var out = Files.newOutputStream(docx)) {
                doc.write(out);
            }
        }
        DocumentReading r = reader.read(docx);
        assertThat(r.readable()).isTrue();
        assertThat(r.unit()).isEqualTo("párrafo");
        assertThat(r.parts()).containsExactly("Primer verso", "Verso en tabla");
    }

    @Test
    void readsOpenDocumentParagraphsAndHeadingsInOrder() throws Exception {
        DocumentReading r = reader.read(odt("c.odt", content("<text:h>Título</text:h><text:p>Verso en LibreOffice</text:p>")));
        assertThat(r.readable()).isTrue();
        assertThat(r.unit()).isEqualTo("párrafo");
        assertThat(r.parts()).containsExactly("Título", "Verso en LibreOffice");
    }

    @Test
    void anOpenDocumentWithADoctypeIsRefusedNeverVerified() throws Exception {
        String withDoctype = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><!DOCTYPE x [<!ENTITY e \"y\">]>"
                + "<office:document-content xmlns:office=\"urn:oasis:names:tc:opendocument:xmlns:office:1.0\""
                + " xmlns:text=\"urn:oasis:names:tc:opendocument:xmlns:text:1.0\"><office:body><office:text>"
                + "<text:p>&e;</text:p></office:text></office:body></office:document-content>";
        assertThat(reader.read(odt("evil.odt", withDoctype)).readable()).isFalse();
    }

    @Test
    void anImageWithoutTesseractIsUnreadableNeverVerified() throws Exception {
        DocumentReading r = new FileDocumentReader("programa-que-no-existe-tesseract").read(image("sin-ocr.png", "Verso de prueba"));
        assertThat(r.readable()).isFalse();
        assertThat(r.reason()).contains("Tesseract");
    }

    @Test
    void anImageIsReadWithSpanishOcrWhenTesseractIsInstalled() throws Exception {
        assumeTrue(tesseractInstalled(), "Tesseract no está instalado: se salta la prueba del OCR");
        DocumentReading r = reader.read(image("verso.png", "Verso de prueba para la cita"));
        assertThat(r.readable()).isTrue();
        assertThat(r.unit()).isEqualTo("imagen");
        assertThat(r.parts().getFirst()).contains("Verso de prueba");
    }

    @Test
    void aBrokenWordOrOpenDocumentFileIsUnreadableNeverVerified() throws Exception {
        assertThat(reader.read(Files.writeString(dir.resolve("roto.docx"), "esto no es un docx")).readable()).isFalse();
        assertThat(reader.read(Files.writeString(dir.resolve("roto.odt"), "esto no es un odt")).readable()).isFalse();
    }

    @Test
    void readsPlainTextAndMarkdown() throws Exception {
        Path txt = Files.writeString(dir.resolve("a.txt"), "﻿Verso uno\nVerso dos", StandardCharsets.UTF_8);
        DocumentReading r = reader.read(txt);
        assertThat(r.readable()).isTrue();
        assertThat(r.unit()).isEqualTo("línea");
        assertThat(r.parts()).containsExactly("Verso uno\nVerso dos");
        assertThat(reader.read(Files.writeString(dir.resolve("b.md"), "# Título")).readable()).isTrue();
    }

    @Test
    void textThatIsNotUtf8OrIsTooBigIsUnreadable() throws Exception {
        Path latin1 = Files.write(dir.resolve("l.txt"), "corazón".getBytes(StandardCharsets.ISO_8859_1));
        assertThat(reader.read(latin1).readable()).isFalse();
        Path big = dir.resolve("big.txt");
        try (var out = Files.newOutputStream(big)) { out.write(new byte[(int) FileDocumentReader.MAX_TEXT_BYTES + 1]); }
        assertThat(reader.read(big).reason()).contains("demasiado grande");
    }

    @Test
    void readsEachPdfPageSeparatelyHeadless() throws Exception {
        Path pdf = pdf("t.pdf", "Portada del libro", "Segunda pagina con versos");
        DocumentReading r = reader.read(pdf);
        assertThat(r.readable()).isTrue();
        assertThat(r.unit()).isEqualTo("página");
        assertThat(r.parts()).hasSize(2);
        assertThat(r.parts().get(1)).contains("Segunda pagina con versos");
        assertThat(System.getProperty("java.awt.headless")).isEqualTo("true");
    }

    @Test
    void aPdfWithoutTextOrBrokenOrOfAnotherFormatIsUnreadableNeverVerified() throws Exception {
        assertThat(reader.read(pdf("scan.pdf", "", "")).reason()).contains("escaneado");
        assertThat(reader.read(Files.writeString(dir.resolve("roto.pdf"), "esto no es un pdf")).readable()).isFalse();
        assertThat(reader.read(Files.writeString(dir.resolve("hoja.xlsx"), "x")).reason()).contains("formato sin soporte");
        assertThat(reader.read(dir.resolve("no-existe.txt")).readable()).isFalse();
    }

    /** Un .odt mínimo: un zip con su content.xml, que es lo único que lee SocialHub. */
    private Path odt(String name, String contentXml) throws Exception {
        Path file = dir.resolve(name);
        try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new java.util.zip.ZipEntry("content.xml"));
            zip.write(contentXml.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return file;
    }

    private static String content(String officeText) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<office:document-content xmlns:office=\"urn:oasis:names:tc:opendocument:xmlns:office:1.0\""
                + " xmlns:text=\"urn:oasis:names:tc:opendocument:xmlns:text:1.0\"><office:body><office:text>"
                + officeText + "</office:text></office:body></office:document-content>";
    }

    private Path image(String name, String text) throws Exception {
        var img = new java.awt.image.BufferedImage(900, 220, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var g = img.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, 900, 220);
        g.setColor(java.awt.Color.BLACK);
        g.setFont(new java.awt.Font("SansSerif", java.awt.Font.PLAIN, 40));
        g.drawString(text, 30, 120);
        g.dispose();
        Path file = dir.resolve(name);
        javax.imageio.ImageIO.write(img, "png", file.toFile());
        return file;
    }

    private static boolean tesseractInstalled() {
        try {
            return new ProcessBuilder("tesseract", "--version").redirectErrorStream(true).start().waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private Path pdf(String name, String... pages) throws Exception {
        Path file = dir.resolve(name);
        try (PDDocument doc = new PDDocument()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (String text : pages) {
                PDPage page = new PDPage();
                doc.addPage(page);
                if (text.isEmpty()) continue;
                try (PDPageContentStream out = new PDPageContentStream(doc, page)) {
                    out.beginText(); out.setFont(font, 12); out.newLineAtOffset(50, 700); out.showText(text); out.endText();
                }
            }
            doc.save(file.toFile());
        }
        return file;
    }

    // ---------------------------------------------------------------- Límites exactos (mutantes vivos)

    /** Un archivo de este tamaño sin escribir sus bytes, para probar los límites: en Linux y macOS ocupa casi nada (disperso); en Windows puede reservar el espacio. */
    private Path sized(String name, long bytes) throws Exception {
        Path file = dir.resolve(name);
        try (var raf = new java.io.RandomAccessFile(file.toFile(), "rw")) {
            raf.setLength(bytes);
        }
        return file;
    }

    /** Un «tesseract» falso: un guion que consume su entrada estándar (si SocialHub no la cerrara, se quedaría esperando) y escribe el texto. */
    private String fakeOcr(String text) throws Exception {
        Path script = dir.resolve("ocr-" + text.length() + ".sh");
        Files.writeString(script, "#!/bin/sh\ncat > /dev/null\nprintf '%s' '" + text + "'\n");
        script.toFile().setExecutable(true);
        return script.toString();
    }

    /** Un .odt cuyo content.xml tiene {@code count} párrafos. */
    private Path odtWithParagraphs(String name, int count) throws Exception {
        var body = new StringBuilder();
        for (int i = 0; i < count; i++) body.append("<text:p>Verso ").append(i).append("</text:p>");
        return odt(name, content(body.toString()));
    }

    /** Un .docx con {@code count} párrafos de texto distinto. */
    private Path wordWithParagraphs(String name, int count) throws Exception {
        Path file = dir.resolve(name);
        try (XWPFDocument doc = new XWPFDocument()) {
            for (int i = 0; i < count; i++) doc.createParagraph().createRun().setText("Verso " + i);
            try (var out = Files.newOutputStream(file)) { doc.write(out); }
        }
        return file;
    }

    @Test
    void aTextFileOfExactlyTheLimitIsRead() throws Exception {
        Path exact = Files.write(dir.resolve("limite.txt"), new byte[(int) FileDocumentReader.MAX_TEXT_BYTES]);
        assertThat(reader.read(exact).readable()).isTrue();
    }

    @Test
    void theSizeLimitsOfTheBinaryFormatsCountTheLimitItselfAndOneByteMoreIsTooBig() throws Exception {
        assertThat(reader.read(sized("limite.pdf", FileDocumentReader.MAX_PDF_BYTES)).reason()).doesNotContain("demasiado grande");
        assertThat(reader.read(sized("limite.docx", FileDocumentReader.MAX_OFFICE_BYTES)).reason()).doesNotContain("demasiado grande");
        assertThat(reader.read(sized("limite.odt", FileDocumentReader.MAX_OFFICE_BYTES)).reason()).doesNotContain("demasiado grande");
        assertThat(new FileDocumentReader("programa-que-no-existe-tesseract")
                .read(sized("limite.png", FileDocumentReader.MAX_IMAGE_BYTES)).reason()).doesNotContain("demasiado grande");
        assertThat(reader.read(sized("mas.pdf", FileDocumentReader.MAX_PDF_BYTES + 1)).reason()).contains("PDF demasiado grande (más de 25 MB)");
        assertThat(reader.read(sized("mas.docx", FileDocumentReader.MAX_OFFICE_BYTES + 1)).reason()).contains("Word demasiado grande");
    }

    @Test
    void anOpenDocumentWhoseContentIsExactlyTheLimitIsRead() throws Exception {
        // Lo que sobra del límite son espacios después del elemento raíz: XML válido y que no crea nodos de texto
        String head = content("<text:p>Verso</text:p>");
        String padded = head + " ".repeat((int) FileDocumentReader.MAX_ODT_CONTENT_BYTES - head.length());
        DocumentReading r = reader.read(odt("limite-contenido.odt", padded));
        assertThat(r.readable()).isTrue();
        assertThat(r.parts()).containsExactly("Verso");
        assertThat(reader.read(odt("mas-contenido.odt", padded + " ")).reason()).contains("demasiado grande al abrirlo");
    }

    @Test
    void aWordDocumentWithTheLimitOfParagraphsIsReadAndOneMoreIsRefused() throws Exception {
        // Con texto distinto en cada párrafo: los párrafos vacíos se comprimen tanto que POI los rechaza como bomba zip
        assertThat(reader.read(wordWithParagraphs("limite.docx", FileDocumentReader.MAX_PARAGRAPHS)).readable()).isTrue();
        assertThat(reader.read(wordWithParagraphs("mas.docx", FileDocumentReader.MAX_PARAGRAPHS + 1)).reason())
                .contains("Word con más de 20000 párrafos");
    }

    @Test
    void anOpenDocumentWithTheLimitOfParagraphsIsReadAndOneMoreIsRefused() throws Exception {
        assertThat(reader.read(odtWithParagraphs("limite.odt", FileDocumentReader.MAX_PARAGRAPHS)).readable()).isTrue();
        assertThat(reader.read(odtWithParagraphs("mas.odt", FileDocumentReader.MAX_PARAGRAPHS + 1)).reason())
                .contains("documento con más de 20000 párrafos");
    }

    @Test
    void aPdfWithTheLimitOfPagesIsTriedAndOnePageMoreIsRefused() throws Exception {
        String[] limit = new String[FileDocumentReader.MAX_PAGES];
        Arrays.fill(limit, "");
        assertThat(reader.read(pdf("limite.pdf", limit)).reason()).doesNotContain("páginas").contains("escaneado");
        String[] over = new String[FileDocumentReader.MAX_PAGES + 1];
        Arrays.fill(over, "");
        assertThat(reader.read(pdf("mas.pdf", over)).reason()).contains("más de 300 páginas");
    }

    @Test
    void eachPdfPageIsReadAloneAndTwentyCharactersIsTheMinimum() throws Exception {
        assertThat(reader.read(pdf("dos.pdf", "Primera pagina del libro", "Segunda pagina del libro")).parts())
                .extracting(String::strip).containsExactly("Primera pagina del libro", "Segunda pagina del libro");
        assertThat(reader.read(pdf("veinte.pdf", "a".repeat(20))).readable()).isTrue();
        assertThat(reader.read(pdf("diecinueve.pdf", "a".repeat(19))).reason()).contains("escaneado");
    }

    @Test
    void aTextFromOcrOfTwentyCharactersIsTheMinimumAndTheInputIsClosed() throws Exception {
        assumeFalse(System.getProperty("os.name", "").startsWith("Windows"), "el OCR falso es un guion de shell");
        Path image = Files.write(dir.resolve("ocr.png"), new byte[] {1});
        assertThat(new FileDocumentReader(fakeOcr("abcdefghijklmnopqrs")).read(image).readable()).isFalse();
        DocumentReading r = new FileDocumentReader(fakeOcr("abcdefghijklmnopqrst")).read(image);
        assertThat(r.readable()).isTrue();
        assertThat(r.parts()).containsExactly("abcdefghijklmnopqrst");
    }
}
