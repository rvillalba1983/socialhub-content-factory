package com.socialhub.publishing.domain;

import java.nio.file.Path;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/**
 * Lee el texto de un documento de la promoción (txt, md, PDF con texto, Word, odt e imágenes con OCR), con límites de
 * tamaño, páginas y tiempo.
 */
@SecondaryPort
public interface DocumentReader {

    DocumentReading read(Path file);
}
