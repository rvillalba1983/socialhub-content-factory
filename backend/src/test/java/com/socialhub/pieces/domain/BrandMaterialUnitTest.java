package com.socialhub.pieces.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Los casos límite de la portada de la marca y del recorrido del material. */
class BrandMaterialUnitTest {

    @TempDir Path root;

    @Test
    void aFolderCalledPortadaIsNotACover() throws Exception {
        Files.createDirectory(root.resolve("portada.png"));
        assertThat(BrandMaterial.cover(root)).isEmpty();
        Path real = Files.writeString(root.resolve("portada.jpeg"), "x");
        assertThat(BrandMaterial.cover(root)).contains(real);
    }

    @Test
    void withTheSameExtensionTheFirstNameInOrderWins() throws Exception {
        Path upper = Files.writeString(root.resolve("Portada.jpg"), "x");
        Path lower = root.resolve("portada.JPG");
        Files.writeString(lower, "y");
        assumeTrue(Files.list(root).count() == 2, "el sistema de archivos no distingue mayúsculas");
        assertThat(BrandMaterial.cover(root)).contains(upper);
    }

    @Test
    void aFolderWithAnImageNameIsNotListedAsMaterial() throws Exception {
        Files.createDirectory(root.resolve("foto.png"));
        Files.writeString(root.resolve("real.png"), "x");
        assertThat(BrandMaterial.scan(List.of(root)).files()).containsExactly("real png");
    }

    @Test
    void theScanStopsAtTwentyThousandFiles() throws Exception {
        Path many = Files.createDirectory(root.resolve("muchos"));
        for (int i = 0; i < 20_001; i++) Files.createFile(many.resolve("f" + i + ".png"));
        BrandMaterial.Scan scan = BrandMaterial.scan(List.of(root));
        assertThat(scan.files()).hasSize(20_000);
    }
}
