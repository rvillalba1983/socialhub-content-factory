package com.socialhub.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AppPathsUnitTest {

    @TempDir Path temp;

    private static SocialHubProperties props(String dir) {
        return new SocialHubProperties(dir, null, null, null);
    }

    @Test
    void theSubfoldersHangFromTheConfiguredDataDirectory() {
        Path data = temp.resolve("a/../datos");
        AppPaths paths = new AppPaths(props(data.toString()));
        Path expected = temp.resolve("datos").toAbsolutePath().normalize();
        assertThat(paths.dataDir()).isEqualTo(expected).exists().isDirectory();
        assertThat(paths.postgresData()).isEqualTo(expected.resolve("pgdata"));
        assertThat(paths.logs()).isEqualTo(expected.resolve("logs"));
        assertThat(paths.runtime()).isEqualTo(expected.resolve("runtime"));
    }

    @Test
    void aBlankOrMissingDirectoryMeansTheDefaultOneForThisSystem() {
        org.junit.jupiter.api.Assumptions.assumeTrue(System.getenv("LOCALAPPDATA") == null && System.getenv("XDG_DATA_HOME") == null,
                "con LOCALAPPDATA o XDG_DATA_HOME definidas se crearía la carpeta de datos real");
        String saved = System.getProperty("user.home");
        System.setProperty("user.home", temp.toString());
        try {
            Path expected = AppPaths.defaultDataDir().toAbsolutePath().normalize();
            assertThat(new AppPaths(props(null)).dataDir()).isEqualTo(expected);
            assertThat(new AppPaths(props("   ")).dataDir()).isEqualTo(expected);
            assertThat(expected).isDirectory();
        } finally {
            System.setProperty("user.home", saved);
        }
    }

    @Test
    void theDefaultDirectoryDependsOnTheOperatingSystem() {
        String os = System.getProperty("os.name");
        String home = System.getProperty("user.home");
        try {
            System.setProperty("user.home", "/home/ana");
            System.setProperty("os.name", "Mac OS X");
            assertThat(AppPaths.defaultDataDir()).isEqualTo(Path.of("/home/ana", "Library", "Application Support", "SocialHub"));
            System.setProperty("os.name", "Linux");
            Path linux = AppPaths.defaultDataDir();
            String xdg = System.getenv("XDG_DATA_HOME");
            assertThat(linux).isEqualTo(xdg != null && !xdg.isBlank() ? Path.of(xdg, "socialhub") : Path.of("/home/ana", ".local", "share", "socialhub"));
            System.setProperty("os.name", "Windows 11");
            String local = System.getenv("LOCALAPPDATA");
            assertThat(AppPaths.defaultDataDir()).isEqualTo(Path.of(local != null && !local.isBlank() ? local : "/home/ana\\AppData\\Local", "SocialHub"));
        } finally {
            System.setProperty("os.name", os);
            System.setProperty("user.home", home);
        }
    }

    @Test
    void aFileInTheWayStopsTheStart() throws Exception {
        Path file = Files.writeString(temp.resolve("archivo"), "x");
        assertThatThrownBy(() -> new AppPaths(props(file.resolve("hijo").toString())))
                .isInstanceOf(java.io.UncheckedIOException.class).hasMessageContaining("No se puede crear la carpeta de datos");
    }
}
