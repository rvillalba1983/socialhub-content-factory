package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AiFoldersUnitTest {

    @TempDir Path dir;

    @Test
    void theNamesOfTheExchangeFolders() {
        assertThat(AiFolders.TO_CLAUDE).isEqualTo("para-claude");
        assertThat(AiFolders.FROM_CLAUDE).isEqualTo("de-claude");
        assertThat(AiFolders.TO_CLAUDE_PC).isEqualTo("para-claude-pc");
    }

    @Test
    void aFolderThatExistsIsAvailable() {
        assertThat(AiFolders.available(dir.toString())).isTrue();
    }

    @Test
    void aMissingFolderOrAFileIsNot() throws IOException {
        assertThat(AiFolders.available(dir.resolve("no-existe").toString())).isFalse();
        Path file = Files.createFile(dir.resolve("archivo.txt"));
        assertThat(AiFolders.available(file.toString())).isFalse();
    }

    @Test
    void aPathThatIsNotValidIsNotAvailableAndDoesNotFail() {
        assertThat(AiFolders.available("carpeta\0rota")).isFalse();
    }
}
