package com.socialhub.launcher.adapter.out.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.socialhub.platform.AppPaths;
import com.socialhub.platform.SocialHubProperties;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileAutostartPreferenceUnitTest {

    @TempDir Path data;

    private FileAutostartPreference preference() {
        return new FileAutostartPreference(new AppPaths(new SocialHubProperties(data.toString(), null, null, null)));
    }

    private Path file() throws Exception {
        return data.toRealPath().resolve("arranque-con-sistema.txt");
    }

    @Test
    void withoutAFileThereIsNoPreference() {
        assertThat(preference().get()).isEmpty();
    }

    @Test
    void setWritesSiOrNoAndGetReadsItBack() throws Exception {
        var preference = preference();
        preference.set(true);
        assertThat(Files.readString(file())).isEqualTo("si");
        assertThat(preference.get()).contains(true);
        preference.set(false);
        assertThat(Files.readString(file())).isEqualTo("no");
        assertThat(preference.get()).contains(false);
    }

    @Test
    void theValueIsReadIgnoringCaseAndWhitespaceAndAnythingElseMeansNoPreference() throws Exception {
        var preference = preference();
        Files.writeString(file(), "  SI \n");
        assertThat(preference.get()).contains(true);
        Files.writeString(file(), "No");
        assertThat(preference.get()).contains(false);
        Files.writeString(file(), "quizá");
        assertThat(preference.get()).isEqualTo(Optional.empty());
    }

    @Test
    void aFolderInPlaceOfTheFileIsNotAPreferenceAndCannotBeWritten() throws Exception {
        Files.createDirectory(file());
        var preference = preference();
        assertThat(preference.get()).isEmpty();
        assertThatThrownBy(() -> preference.set(true)).isInstanceOf(UncheckedIOException.class);
    }
}
