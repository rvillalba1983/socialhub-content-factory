package com.socialhub.pieces.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.pieces.MissingMaterial;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.PublishingQueries.AwaitingContent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Qué publicaciones por producir no tienen todavía imagen o vídeo propio en las carpetas de material. */
class MissingMaterialServiceUnitTest {

    @TempDir Path material;

    private final WeeklySpecHandler specs = mock(WeeklySpecHandler.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final BrandLooks looks = mock(BrandLooks.class);
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-01T10:00:00Z"));
    private final Clock clock = new Clock() {
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    };
    private MissingMaterialService service;

    private static AwaitingContent pending(String id, String title) {
        return new AwaitingContent(id, title, Instant.parse("2026-12-05T10:00:00Z"));
    }

    @BeforeEach
    void setUp() {
        service = new MissingMaterialService(specs, promotions, looks, clock);
        when(promotions.visualStyleOf("p")).thenReturn("estilo");
        when(promotions.materialFolders("p")).thenReturn(List.of(material.toString()));
        when(looks.cover("p")).thenReturn(Optional.empty());
    }

    @Test
    void withNothingPendingTheReportIsEmptyAndNothingIsScanned() {
        when(specs.pending(any(), any())).thenReturn(List.of());
        assertThat(service.of("p")).isEqualTo(new MissingMaterial.Report(true, 0, List.of(), null, "estilo"));
    }

    @Test
    void reportsTheTitlesWithoutMaterialOnceEachAndTheCover() throws IOException {
        Files.createFile(material.resolve("granada_noche.jpg"));
        when(looks.cover("p")).thenReturn(Optional.of(Path.of("/x/portada.png")));
        when(specs.pending(any(), any())).thenReturn(List.of(pending("1", "Granada noche"), pending("2", "Sevilla amanecer"),
                pending("3", "Sevilla amanecer"), pending("4", "Madrid")));
        MissingMaterial.Report report = service.of("p");
        assertThat(report.accessible()).isTrue();
        assertThat(report.pending()).isEqualTo(4);
        assertThat(report.missing()).containsExactly("Sevilla amanecer", "Madrid");
        assertThat(report.cover()).isEqualTo("portada.png");
        assertThat(report.visualStyle()).isEqualTo("estilo");
    }

    @Test
    void withoutAnyReachableFolderItSaysSoAndListsNothingMissing() {
        when(promotions.materialFolders("p")).thenReturn(List.of(material.resolve("no-existe").toString(), "ruta\0rota"));
        when(specs.pending(any(), any())).thenReturn(List.of(pending("1", "Granada")));
        MissingMaterial.Report report = service.of("p");
        assertThat(report.accessible()).isFalse();
        assertThat(report.pending()).isEqualTo(1);
        assertThat(report.missing()).isEmpty();
    }

    @Test
    void theScanIsKeptForAMinuteAndThenRepeated() throws IOException {
        when(specs.pending(any(), any())).thenReturn(List.of(pending("1", "Granada")));
        assertThat(service.of("p").missing()).containsExactly("Granada");
        Files.createFile(material.resolve("granada.jpg"));
        now.set(now.get().plusSeconds(59));
        assertThat(service.of("p").missing()).containsExactly("Granada");
        verify(promotions, times(1)).materialFolders("p");
        now.set(Instant.parse("2026-12-01T10:01:00Z"));
        assertThat(service.of("p").missing()).isEmpty();
        verify(promotions, times(2)).materialFolders("p");
        assertThat(MissingMaterialService.CACHE).hasSeconds(60);
    }
}
