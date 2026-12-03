package com.socialhub.publishing.adapter.out.documents;

import com.socialhub.publishing.domain.DocumentReader;
import com.socialhub.publishing.domain.DocumentReading;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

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
    static final long MAX_ODT_CONTENT_BYTES = 50L * 1024 * 1024;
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
    public DocumentReading read(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        try {
            long size = Files.size(file);
            if (name.endsWith(".txt") || name.endsWith(".md") || name.endsWith(".markdown")) return text(file, size);
            if (name.endsWith(".pdf")) return pdf(file, size);
            if (name.endsWith(".docx")) return docx(file, size);
            if (name.endsWith(".odt")) return odt(file, size);
            if (name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg")) return image(file, size);
            return DocumentReading.unreadable("formato sin soporte (solo txt, md, PDF con texto, docx, odt e imágenes)");
        } catch (Exception e) {
            return DocumentReading.unreadable("no se pudo leer el documento");
        }
    }

    /** Imagen: el texto sale del OCR de Tesseract en español. Sin Tesseract o si falla, no se lee («sin verificar»). */
    private DocumentReading image(Path file, long size) throws IOException, InterruptedException {
        if (size > MAX_IMAGE_BYTES) return DocumentReading.unreadable("imagen demasiado grande (más de 10 MB)");
        Process process;
        try {
            process = new ProcessBuilder(tesseract, file.toAbsolutePath().toString(), "stdout", "-l", OCR_LANGUAGE)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException e) {
            return DocumentReading.unreadable("no está instalado Tesseract (OCR), así que la imagen no se puede leer");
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
            return DocumentReading.unreadable("la imagen tarda demasiado en leerse");
        }
        if (process.exitValue() != 0) {
            return DocumentReading.unreadable("no se pudo leer la imagen (¿falta el idioma español de Tesseract?)");
        }
        String text = new String(output.join(), StandardCharsets.UTF_8).strip();
        if (text.length() < 20) return DocumentReading.unreadable("la imagen no tiene texto que se pueda leer");
        return new DocumentReading(true, "imagen", List.of(text), null);
    }

    private static DocumentReading text(Path file, long size) throws IOException {
        if (size > MAX_TEXT_BYTES) return DocumentReading.unreadable("documento demasiado grande (más de 5 MB)");
        try {
            var decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            String text = decoder.decode(java.nio.ByteBuffer.wrap(Files.readAllBytes(file))).toString();
            if (text.startsWith("﻿")) text = text.substring(1);
            return new DocumentReading(true, "línea", List.of(text), null);
        } catch (CharacterCodingException e) {
            return DocumentReading.unreadable("el texto no está en UTF-8");
        }
    }

    private static DocumentReading pdf(Path file, long size) throws IOException {
        if (size > MAX_PDF_BYTES) return DocumentReading.unreadable("PDF demasiado grande (más de 25 MB)");
        long deadline = System.nanoTime() + MAX_TIME.toNanos();
        try (PDDocument doc = Loader.loadPDF(file.toFile())) {
            if (doc.isEncrypted()) return DocumentReading.unreadable("PDF protegido con contraseña");
            int pages = doc.getNumberOfPages();
            if (pages > MAX_PAGES) return DocumentReading.unreadable("PDF con más de " + MAX_PAGES + " páginas");
            PDFTextStripper stripper = new PDFTextStripper();
            List<String> parts = new ArrayList<>();
            long chars = 0;
            for (int page = 1; page <= pages; page++) {
                if (System.nanoTime() > deadline) return DocumentReading.unreadable("el PDF tarda demasiado en leerse");
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(doc);
                chars += text.strip().length();
                parts.add(text);
            }
            if (chars < 20) return DocumentReading.unreadable("el PDF no tiene texto (¿está escaneado?)");
            return new DocumentReading(true, "página", parts, null);
        }
    }

    /** Word: párrafos y celdas de tabla, en el orden del documento. */
    private static DocumentReading docx(Path file, long size) throws IOException {
        if (size > MAX_OFFICE_BYTES) return DocumentReading.unreadable("Word demasiado grande (más de 25 MB)");
        long deadline = System.nanoTime() + MAX_TIME.toNanos();
        try (java.io.InputStream in = Files.newInputStream(file); XWPFDocument doc = new XWPFDocument(in)) {
            List<String> parts = new ArrayList<>();
            for (IBodyElement element : doc.getBodyElements()) {
                if (System.nanoTime() > deadline) return DocumentReading.unreadable("el Word tarda demasiado en leerse");
                if (element instanceof XWPFParagraph p) {
                    parts.add(p.getText());
                } else if (element instanceof XWPFTable table) {
                    for (XWPFTableRow row : table.getRows()) {
                        for (XWPFTableCell cell : row.getTableCells()) {
                            for (XWPFParagraph p : cell.getParagraphs()) parts.add(p.getText());
                        }
                    }
                }
                if (parts.size() > MAX_PARAGRAPHS) return DocumentReading.unreadable("Word con más de " + MAX_PARAGRAPHS + " párrafos");
            }
            return new DocumentReading(true, "párrafo", parts, null);
        }
    }

    /**
     * OpenDocument (LibreOffice): el .odt es un zip; se lee su content.xml con el analizador de la JVM, en modo seguro
     * (sin DOCTYPE ni entidades). Cada párrafo y título, en orden. Sin librería: así no entra Xerces (decisión 84).
     */
    private static DocumentReading odt(Path file, long size) throws Exception {
        if (size > MAX_OFFICE_BYTES) return DocumentReading.unreadable("documento de LibreOffice demasiado grande (más de 25 MB)");
        long deadline = System.nanoTime() + MAX_TIME.toNanos();
        try (ZipFile zip = new ZipFile(file.toFile())) {
            ZipEntry entry = zip.getEntry("content.xml");
            if (entry == null) return DocumentReading.unreadable("no es un documento de LibreOffice válido");
            byte[] xml;
            try (InputStream in = zip.getInputStream(entry)) {
                xml = in.readNBytes((int) Math.min(MAX_ODT_CONTENT_BYTES + 1, Integer.MAX_VALUE));
            }
            if (xml.length > MAX_ODT_CONTENT_BYTES) return DocumentReading.unreadable("documento de LibreOffice demasiado grande al abrirlo");
            NodeList all = parseSecurely(xml).getElementsByTagNameNS(ODF_TEXT_NS, "*");
            List<String> parts = new ArrayList<>();
            for (int i = 0; i < all.getLength(); i++) {
                if (System.nanoTime() > deadline) return DocumentReading.unreadable("el documento tarda demasiado en leerse");
                Element element = (Element) all.item(i);
                if ("p".equals(element.getLocalName()) || "h".equals(element.getLocalName())) {
                    parts.add(element.getTextContent());
                }
                if (parts.size() > MAX_PARAGRAPHS) return DocumentReading.unreadable("documento con más de " + MAX_PARAGRAPHS + " párrafos");
            }
            return new DocumentReading(true, "párrafo", parts, null);
        }
    }

    /** Lectura de XML con el procesado seguro que ya usa el kit de marca: sin DOCTYPE, sin entidades y sin nada de fuera. */
    private static Document parseSecurely(byte[] xml) throws ParserConfigurationException, IOException, SAXException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        DocumentBuilder builder = factory.newDocumentBuilder();
        builder.setEntityResolver((publicId, systemId) -> new InputSource(new StringReader("")));
        return builder.parse(new ByteArrayInputStream(xml));
    }
}
