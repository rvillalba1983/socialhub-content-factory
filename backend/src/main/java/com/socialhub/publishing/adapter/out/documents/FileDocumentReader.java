package com.socialhub.publishing.adapter.out.documents;

import com.socialhub.publishing.domain.DocumentReader;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.odftoolkit.odfdom.doc.OdfTextDocument;
import org.springframework.stereotype.Component;
import org.w3c.dom.NodeList;

/**
 * Lee txt y md (UTF-8), PDF con texto (Apache PDFBox, sin OCR), Word (.docx, Apache POI), OpenDocument (.odt, odfdom) e
 * imágenes (OCR con Tesseract, en español; decisión 85). Límites: tamaño del archivo, páginas o párrafos y tiempo; si se
 * pasa de alguno, el documento cuenta como no legible
 * (la cita queda «sin verificar», nunca «verificada»).
 */
@Component
class FileDocumentReader implements DocumentReader {

    static final long MAX_TEXT_BYTES = 5L * 1024 * 1024;
    static final long MAX_PDF_BYTES = 25L * 1024 * 1024;
    static final long MAX_OFFICE_BYTES = 25L * 1024 * 1024;
    static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
    static final int MAX_PAGES = 300;
    static final int MAX_PARAGRAPHS = 20_000;
    static final Duration MAX_TIME = Duration.ofSeconds(20);
    private static final String ODF_TEXT_NS = "urn:oasis:names:tc:opendocument:xmlns:text:1.0";
    private static final String OCR_LANGUAGE = "spa";

    static {
        // Sin pantalla (el instalador no tiene): PDFBox no necesita AWT para extraer texto
        System.setProperty("java.awt.headless", "true");
    }

    /** Programa de OCR (Tesseract) que se llama para las imágenes; en pruebas se cambia por uno que no existe. */
    private final String tesseract;

    FileDocumentReader() {
        this("tesseract");
    }

    FileDocumentReader(String tesseract) {
        this.tesseract = tesseract;
    }

    @Override
    public Reading read(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        try {
            long size = Files.size(file);
            if (name.endsWith(".txt") || name.endsWith(".md") || name.endsWith(".markdown")) return text(file, size);
            if (name.endsWith(".pdf")) return pdf(file, size);
            if (name.endsWith(".docx")) return docx(file, size);
            if (name.endsWith(".odt")) return odt(file, size);
            if (name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg")) return image(file, size);
            return Reading.unreadable("formato sin soporte (solo txt, md, PDF con texto, docx, odt e imágenes)");
        } catch (Exception e) {
            return Reading.unreadable("no se pudo leer el documento");
        }
    }

    /** Imagen: el texto sale del OCR de Tesseract en español. Sin Tesseract o si falla, no se lee («sin verificar»). */
    private Reading image(Path file, long size) throws IOException, InterruptedException {
        if (size > MAX_IMAGE_BYTES) return Reading.unreadable("imagen demasiado grande (más de 10 MB)");
        Process process;
        try {
            process = new ProcessBuilder(tesseract, file.toAbsolutePath().toString(), "stdout", "-l", OCR_LANGUAGE)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException e) {
            return Reading.unreadable("no está instalado Tesseract (OCR), así que la imagen no se puede leer");
        }
        process.getOutputStream().close();
        var output = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                return process.getInputStream().readAllBytes();
            } catch (IOException e) {
                return new byte[0];
            }
        });
        if (!process.waitFor(MAX_TIME.toSeconds(), java.util.concurrent.TimeUnit.SECONDS)) {
            process.destroyForcibly();
            return Reading.unreadable("la imagen tarda demasiado en leerse");
        }
        if (process.exitValue() != 0) {
            return Reading.unreadable("no se pudo leer la imagen (¿falta el idioma español de Tesseract?)");
        }
        String text = new String(output.join(), StandardCharsets.UTF_8).strip();
        if (text.length() < 20) return Reading.unreadable("la imagen no tiene texto que se pueda leer");
        return new Reading(true, "imagen", List.of(text), null);
    }

    private static Reading text(Path file, long size) throws IOException {
        if (size > MAX_TEXT_BYTES) return Reading.unreadable("documento demasiado grande (más de 5 MB)");
        try {
            var decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            String text = decoder.decode(java.nio.ByteBuffer.wrap(Files.readAllBytes(file))).toString();
            if (text.startsWith("﻿")) text = text.substring(1);
            return new Reading(true, "línea", List.of(text), null);
        } catch (CharacterCodingException e) {
            return Reading.unreadable("el texto no está en UTF-8");
        }
    }

    private static Reading pdf(Path file, long size) throws IOException {
        if (size > MAX_PDF_BYTES) return Reading.unreadable("PDF demasiado grande (más de 25 MB)");
        long deadline = System.nanoTime() + MAX_TIME.toNanos();
        try (PDDocument doc = Loader.loadPDF(file.toFile())) {
            if (doc.isEncrypted()) return Reading.unreadable("PDF protegido con contraseña");
            int pages = doc.getNumberOfPages();
            if (pages > MAX_PAGES) return Reading.unreadable("PDF con más de " + MAX_PAGES + " páginas");
            PDFTextStripper stripper = new PDFTextStripper();
            List<String> parts = new ArrayList<>();
            long chars = 0;
            for (int page = 1; page <= pages; page++) {
                if (System.nanoTime() > deadline) return Reading.unreadable("el PDF tarda demasiado en leerse");
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(doc);
                chars += text.strip().length();
                parts.add(text);
            }
            if (chars < 20) return Reading.unreadable("el PDF no tiene texto (¿está escaneado?)");
            return new Reading(true, "página", parts, null);
        }
    }

    /** Word: párrafos y celdas de tabla, en el orden del documento. */
    private static Reading docx(Path file, long size) throws IOException {
        if (size > MAX_OFFICE_BYTES) return Reading.unreadable("Word demasiado grande (más de 25 MB)");
        long deadline = System.nanoTime() + MAX_TIME.toNanos();
        try (java.io.InputStream in = Files.newInputStream(file); XWPFDocument doc = new XWPFDocument(in)) {
            List<String> parts = new ArrayList<>();
            for (IBodyElement element : doc.getBodyElements()) {
                if (System.nanoTime() > deadline) return Reading.unreadable("el Word tarda demasiado en leerse");
                if (element instanceof XWPFParagraph p) {
                    parts.add(p.getText());
                } else if (element instanceof XWPFTable table) {
                    for (XWPFTableRow row : table.getRows()) {
                        for (XWPFTableCell cell : row.getTableCells()) {
                            for (XWPFParagraph p : cell.getParagraphs()) parts.add(p.getText());
                        }
                    }
                }
                if (parts.size() > MAX_PARAGRAPHS) return Reading.unreadable("Word con más de " + MAX_PARAGRAPHS + " párrafos");
            }
            return new Reading(true, "párrafo", parts, null);
        }
    }

    /** OpenDocument (LibreOffice): cada párrafo y título del contenido, en orden. */
    private static Reading odt(Path file, long size) throws Exception {
        if (size > MAX_OFFICE_BYTES) return Reading.unreadable("documento de LibreOffice demasiado grande (más de 25 MB)");
        long deadline = System.nanoTime() + MAX_TIME.toNanos();
        try (OdfTextDocument doc = OdfTextDocument.loadDocument(file.toFile())) {
            NodeList paragraphs = doc.getContentRoot().getElementsByTagNameNS(ODF_TEXT_NS, "p");
            if (paragraphs.getLength() > MAX_PARAGRAPHS) return Reading.unreadable("documento con más de " + MAX_PARAGRAPHS + " párrafos");
            List<String> parts = new ArrayList<>();
            for (int i = 0; i < paragraphs.getLength(); i++) {
                if (System.nanoTime() > deadline) return Reading.unreadable("el documento tarda demasiado en leerse");
                parts.add(paragraphs.item(i).getTextContent());
            }
            return new Reading(true, "párrafo", parts, null);
        }
    }
}
