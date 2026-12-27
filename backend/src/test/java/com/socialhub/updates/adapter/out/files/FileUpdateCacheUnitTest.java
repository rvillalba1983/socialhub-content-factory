package com.socialhub.updates.adapter.out.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.socialhub.platform.AppPaths;
import com.socialhub.platform.SocialHubProperties;
import com.socialhub.updates.domain.Release;
import com.socialhub.updates.domain.UpdateCheck;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** actualizaciones.json: lo que se guarda se lee igual, y un archivo roto o ausente es «sin datos». */
class FileUpdateCacheUnitTest {

    @TempDir Path data;

    private FileUpdateCache cache() {
        return new FileUpdateCache(new AppPaths(new SocialHubProperties(data.toString(), null, null, null)));
    }

    @Test
    void withoutAFileThereIsNothing() {
        assertThat(cache().load()).isEmpty();
    }

    @Test
    void aSavedCheckWithAReleaseIsReadBackIdentical() throws Exception {
        Release release = new Release("1.2.3", "https://github.com/x/y/releases/1",
                List.of(new Release.Asset("a.msi", "https://x/a.msi"), new Release.Asset("b.dmg", "https://x/b.dmg")));
        UpdateCheck check = new UpdateCheck(Instant.parse("2026-12-01T10:15:30Z"), true, release);
        cache().save(check);
        assertThat(cache().load()).contains(check);
        String raw = Files.readString(data.resolve("actualizaciones.json"));
        assertThat(raw).contains("\"checked_at\":\"2026-12-01T10:15:30Z\"", "\"ok\":true", "\"version\":\"1.2.3\"",
                "\"page_url\":\"https://github.com/x/y/releases/1\"", "\"name\":\"a.msi\"", "\"url\":\"https://x/b.dmg\"");
    }

    @Test
    void aFailedCheckWithoutReleaseRoundTripsAndWritesNoLatest() throws Exception {
        UpdateCheck check = new UpdateCheck(Instant.parse("2026-12-02T00:00:00Z"), false, null);
        cache().save(check);
        assertThat(cache().load()).contains(check);
        assertThat(Files.readString(data.resolve("actualizaciones.json"))).doesNotContain("latest").contains("\"ok\":false");
    }

    @Test
    void missingFieldsFallBackToEmptyValues() throws Exception {
        Files.writeString(data.resolve("actualizaciones.json"),
                "{\"checked_at\":\"2026-12-03T08:00:00Z\",\"latest\":{\"assets\":[{}]}}");
        UpdateCheck loaded = cache().load().orElseThrow();
        assertThat(loaded.ok()).isFalse();
        assertThat(loaded.latest()).isEqualTo(new Release("", "", List.of(new Release.Asset("", ""))));
    }

    @Test
    void aLatestThatIsNotAnObjectMeansNoRelease() throws Exception {
        Files.writeString(data.resolve("actualizaciones.json"), "{\"checked_at\":\"2026-12-03T08:00:00Z\",\"ok\":true,\"latest\":\"x\"}");
        assertThat(cache().load()).contains(new UpdateCheck(Instant.parse("2026-12-03T08:00:00Z"), true, null));
    }

    @Test
    void brokenContentIsTreatedAsNoData() throws Exception {
        Path file = data.resolve("actualizaciones.json");
        Files.writeString(file, "{ esto no es json");
        assertThat(cache().load()).isEmpty();
        Files.writeString(file, "{\"checked_at\":\"ayer\"}");
        assertThat(cache().load()).isEmpty();
        Files.writeString(file, "{}");
        assertThat(cache().load()).isEmpty();
    }

    @Test
    void aFolderInTheWayIsNotAFileAndSavingFailsLoudly() throws Exception {
        Files.createDirectory(data.resolve("actualizaciones.json"));
        assertThat(cache().load()).isEmpty();
        assertThatThrownBy(() -> cache().save(new UpdateCheck(Instant.now(), true, null))).isInstanceOf(UncheckedIOException.class);
    }
}
