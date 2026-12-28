package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.publishing.domain.VideoInfo;
import com.socialhub.tools.Ffmpeg;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Mirar un vídeo con ffprobe y recordar el resultado mientras el archivo no cambie. Sin Spring ni ffprobe de verdad:
 * el puerto de FFmpeg es un mock (la prueba con ffprobe real es {@code VideoInspectionsTest}).
 */
class VideoInspectionsUnitTest {

    @TempDir Path dir;

    private final Ffmpeg ffmpeg = mock(Ffmpeg.class);
    private VideoInspections inspections;

    @BeforeEach
    void setUp() throws InterruptedException {
        inspections = new VideoInspections(ffmpeg);
        when(ffmpeg.probeVideo(any(), any())).thenReturn(Optional.of(new Ffmpeg.VideoInfo(true, true, 1080, 1920)));
    }

    @AfterEach
    void clearInterrupt() {
        Thread.interrupted();
    }

    private Path video(String name) throws IOException {
        return Files.write(dir.resolve(name), new byte[]{1, 2, 3});
    }

    @Test
    void theProbeResultIsPassedOnFieldByField() throws Exception {
        Path file = video("a.mp4");
        when(ffmpeg.probeVideo(file, Duration.ofSeconds(10))).thenReturn(Optional.of(new Ffmpeg.VideoInfo(true, false, 640, 480)));

        assertThat(inspections.inspect(file)).contains(new VideoInfo(true, false, 640, 480));
    }

    @Test
    void anUnreadableFileIsReportedAsSuch() throws Exception {
        Path file = video("roto.mp4");
        when(ffmpeg.probeVideo(file, Duration.ofSeconds(10))).thenReturn(Optional.of(new Ffmpeg.VideoInfo(false, false, 0, 0)));

        assertThat(inspections.inspect(file)).contains(new VideoInfo(false, false, 0, 0));
    }

    @Test
    void aFileThatDoesNotExistGivesNothingAndIsNotProbed() throws Exception {
        assertThat(inspections.inspect(dir.resolve("no-esta.mp4"))).isEmpty();

        verify(ffmpeg, never()).probeVideo(any(), any());
    }

    @Test
    void theSameUnchangedFileIsProbedOnlyOnce() throws Exception {
        Path file = video("a.mp4");

        var first = inspections.inspect(file);
        var second = inspections.inspect(file);

        assertThat(second).isEqualTo(first).contains(new VideoInfo(true, true, 1080, 1920));
        verify(ffmpeg, times(1)).probeVideo(any(), any());
    }

    @Test
    void theSameFileByAnotherSpellingOfItsPathSharesTheMemory() throws Exception {
        Path file = video("a.mp4");
        Path roundabout = dir.resolve("sub").resolve("..").resolve("a.mp4");
        Files.createDirectories(dir.resolve("sub"));

        inspections.inspect(file);
        inspections.inspect(roundabout);

        verify(ffmpeg, times(1)).probeVideo(any(), any());
    }

    @Test
    void aFileThatChangesSizeIsProbedAgain() throws Exception {
        Path file = video("a.mp4");
        FileTime before = Files.getLastModifiedTime(file);
        inspections.inspect(file);

        // Cambia el tamaño pero no la fecha: solo el tamaño distingue esta versión de la anterior
        Files.write(file, new byte[]{1, 2, 3, 4, 5});
        Files.setLastModifiedTime(file, before);
        inspections.inspect(file);

        verify(ffmpeg, times(2)).probeVideo(any(), any());
    }

    @Test
    void aFileThatChangesDateIsProbedAgain() throws Exception {
        Path file = video("a.mp4");
        inspections.inspect(file);

        Files.setLastModifiedTime(file, FileTime.fromMillis(Files.getLastModifiedTime(file).toMillis() + 60_000));
        inspections.inspect(file);

        verify(ffmpeg, times(2)).probeVideo(any(), any());
    }

    @Test
    void twoDifferentFilesAreProbedSeparately() throws Exception {
        inspections.inspect(video("a.mp4"));
        inspections.inspect(video("b.mp4"));

        verify(ffmpeg, times(2)).probeVideo(any(), any());
    }

    @Test
    void noAnswerGivesNothingAndIsNotRemembered() throws Exception {
        Path file = video("a.mp4");
        when(ffmpeg.probeVideo(any(), any())).thenReturn(Optional.empty());

        assertThat(inspections.inspect(file)).isEmpty();
        assertThat(inspections.inspect(file)).isEmpty();

        verify(ffmpeg, times(2)).probeVideo(any(), any());
    }

    @Test
    void anInterruptedProbeGivesNothingAndKeepsTheInterruption() throws Exception {
        Path file = video("a.mp4");
        when(ffmpeg.probeVideo(any(), any())).thenThrow(new InterruptedException("cortado"));

        assertThat(inspections.inspect(file)).isEmpty();

        assertThat(Thread.currentThread().isInterrupted()).isTrue();
    }

    @Test
    void aFailureOfTheProbeGivesNothingAndIsNotRemembered() throws Exception {
        Path file = video("a.mp4");
        when(ffmpeg.probeVideo(any(), any())).thenThrow(new IllegalStateException("ffprobe roto"));

        assertThat(inspections.inspect(file)).isEmpty();
        assertThat(inspections.inspect(file)).isEmpty();

        verify(ffmpeg, times(2)).probeVideo(any(), any());
        assertThat(Thread.currentThread().isInterrupted()).isFalse();
    }

    @Test
    void aMissingNativeLibraryGivesNothing() throws Exception {
        Path file = video("a.mp4");
        when(ffmpeg.probeVideo(any(), any())).thenThrow(new UnsatisfiedLinkError("sin librería"));

        assertThat(inspections.inspect(file)).isEmpty();
    }

    @Test
    void theMemoryIsEmptiedWhenItReachesFiveHundredFiles() throws Exception {
        Path first = null;
        for (int i = 0; i < 500; i++) {
            Path file = video("v" + i + ".mp4");
            if (first == null) first = file;
            inspections.inspect(file);
        }
        verify(ffmpeg, times(500)).probeVideo(any(), any());

        // Con 500 recordados todavía no se ha vaciado nada: el primero sigue sabido
        inspections.inspect(first);
        verify(ffmpeg, times(500)).probeVideo(any(), any());

        // El 501 llena la memoria: se vacía y solo queda él
        Path last = video("v500.mp4");
        inspections.inspect(last);
        verify(ffmpeg, times(501)).probeVideo(any(), any());
        inspections.inspect(last);
        verify(ffmpeg, times(501)).probeVideo(any(), any());

        inspections.inspect(first);
        verify(ffmpeg, times(502)).probeVideo(any(), any());
    }
}
