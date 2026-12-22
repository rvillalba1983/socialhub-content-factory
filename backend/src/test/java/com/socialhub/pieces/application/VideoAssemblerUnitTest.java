package com.socialhub.pieces.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.tools.Ffmpeg;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

/** Los argumentos de FFmpeg del montaje por escenas, sin ejecutar FFmpeg. */
class VideoAssemblerUnitTest {

    @TempDir Path dir;

    private final Ffmpeg ffmpeg = mock(Ffmpeg.class);
    private final VideoAssembler assembler = new VideoAssembler(ffmpeg);

    @SuppressWarnings("unchecked")
    private List<String> captured(String label) throws InterruptedException {
        ArgumentCaptor<List<String>> args = ArgumentCaptor.forClass(List.class);
        verify(ffmpeg).run(eq(label), args.capture(), eq(Duration.ofMinutes(15)));
        return args.getValue();
    }

    private static String after(List<String> args, String flag) { return args.get(args.indexOf(flag) + 1); }

    @Test
    void theConstantsAreThirtyFramesAndAFadeOfFourTenths() {
        assertThat(VideoAssembler.FPS).isEqualTo(30);
        assertThat(VideoAssembler.FADE_SECONDS).isEqualTo(0.4);
    }

    @Test
    void aSceneWithoutFadesOnlyConvertsThePixelFormat() throws Exception {
        assembler.encodeScene(dir.resolve("i.png"), 4, false, false, dir.resolve("s.mp4"));
        List<String> args = captured("scene");
        assertThat(after(args, "-vf")).isEqualTo("format=yuv420p");
        assertThat(after(args, "-t")).isEqualTo("4.00");
        assertThat(after(args, "-i")).isEqualTo(dir.resolve("i.png").toString());
        assertThat(after(args, "-framerate")).isEqualTo("30");
        assertThat(after(args, "-r")).isEqualTo("30");
        assertThat(after(args, "-g")).isEqualTo("30");
        assertThat(after(args, "-bf")).isEqualTo("0");
        assertThat(after(args, "-c:v")).isEqualTo("libx264");
        assertThat(after(args, "-preset")).isEqualTo("veryfast");
        assertThat(after(args, "-crf")).isEqualTo("20");
        assertThat(after(args, "-pix_fmt")).isEqualTo("yuv420p");
        assertThat(args).contains("-y", "-an", "-loop").endsWith(dir.resolve("s.mp4").toString());
        assertThat(after(args, "-loglevel")).isEqualTo("error");
        assertThat(after(args, "-loop")).isEqualTo("1");
        assertThat(after(args, "-movflags")).isEqualTo("+faststart");
    }

    @Test
    void fadeInAndOutAreChainedBeforeThePixelFormat() throws Exception {
        assembler.encodeScene(dir.resolve("i.png"), 3, true, true, dir.resolve("s.mp4"));
        assertThat(after(captured("scene"), "-vf")).isEqualTo("fade=t=in:st=0:d=0.40,fade=t=out:st=2.60:d=0.40,format=yuv420p");
    }

    @Test
    void onlyTheRequestedFadeIsApplied() throws Exception {
        assembler.encodeScene(dir.resolve("i.png"), 2, true, false, dir.resolve("a.mp4"));
        assertThat(after(captured("scene"), "-vf")).isEqualTo("fade=t=in:st=0:d=0.40,format=yuv420p");
    }

    @Test
    void onlyTheOutFadeKeepsItsStart() throws Exception {
        assembler.encodeScene(dir.resolve("i.png"), 2, false, true, dir.resolve("a.mp4"));
        assertThat(after(captured("scene"), "-vf")).isEqualTo("fade=t=out:st=1.60:d=0.40,format=yuv420p");
    }

    @Test
    void aNegativeFadeStartIsClampedToZero() throws Exception {
        assembler.encodeScene(dir.resolve("i.png"), 0.1, false, true, dir.resolve("a.mp4"));
        assertThat(after(captured("scene"), "-vf")).isEqualTo("fade=t=out:st=0.00:d=0.40,format=yuv420p");
    }

    @Test
    void concatWritesTheListRunsAndRemovesIt() throws Exception {
        Path a = dir.resolve("a.mp4"), b = dir.resolve("it's b.mp4");
        Path target = dir.resolve("out.mp4");
        Path list = dir.resolve("out.mp4.txt");
        String[] seen = new String[1];
        doAnswer(i -> { seen[0] = Files.readString(list).replace("\r\n", "\n"); return null; }).when(ffmpeg).run(eq("concat"), any(), any());

        assembler.concat(List.of(a, b), target);

        assertThat(seen[0]).isEqualTo("file '" + a.toAbsolutePath().toString().replace("\\", "/") + "'\n"
                + "file '" + b.toAbsolutePath().toString().replace("\\", "/").replace("'", "'\\''") + "'\n");
        List<String> args = captured("concat");
        assertThat(after(args, "-f")).isEqualTo("concat");
        assertThat(after(args, "-safe")).isEqualTo("0");
        assertThat(after(args, "-i")).isEqualTo(list.toString());
        assertThat(after(args, "-c")).isEqualTo("copy");
        assertThat(after(args, "-movflags")).isEqualTo("+faststart");
        assertThat(args).endsWith(target.toString());
        assertThat(list).doesNotExist();
    }

    @Test
    void aSceneWithALineBreakInItsPathIsRejectedBeforeRunning() {
        org.junit.jupiter.api.Assumptions.assumeFalse(System.getProperty("os.name").toLowerCase().contains("win"), "Windows no admite saltos de línea en una ruta");
        Path bad = Path.of("/tmp/a\nb.mp4");
        assertThatThrownBy(() -> assembler.concat(List.of(bad), dir.resolve("out.mp4")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("tiene un salto de línea")
                .hasMessageContaining("a b.mp4");
        assertThatThrownBy(() -> assembler.concat(List.of(Path.of("/tmp/a\rb.mp4")), dir.resolve("out.mp4")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(dir.resolve("out.mp4.txt")).doesNotExist();
    }

    @Test
    void theListIsRemovedEvenIfFfmpegFails() throws Exception {
        doAnswer(i -> { throw new IOException("falla"); }).when(ffmpeg).run(eq("concat"), any(), any());
        assertThatThrownBy(() -> assembler.concat(List.of(dir.resolve("a.mp4")), dir.resolve("out.mp4"))).isInstanceOf(IOException.class);
        assertThat(dir.resolve("out.mp4.txt")).doesNotExist();
    }

    private Path video() throws IOException { return Files.writeString(dir.resolve("v.mp4"), "video"); }

    private void durations(double video, double audio) throws Exception {
        when(ffmpeg.probeDuration(dir.resolve("v.mp4"))).thenReturn(video);
        when(ffmpeg.probeDuration(dir.resolve("a.mp3"))).thenReturn(audio);
    }

    private void produceTmp() throws Exception {
        doAnswer(i -> {
            List<String> args = i.getArgument(1);
            Files.writeString(Path.of(args.getLast()), "con audio");
            return null;
        }).when(ffmpeg).run(eq("audio"), any(), any());
    }

    @Test
    void audioIsFadedAndCutToTheVideoAndReplacesIt() throws Exception {
        Path video = video();
        durations(30, 100);
        produceTmp();
        assembler.addAudio(video, dir.resolve("a.mp3"), 10);
        List<String> args = captured("audio");
        assertThat(after(args, "-filter_complex")).isEqualTo("[1:a]afade=t=in:d=1.50,afade=t=out:st=27.00:d=3.00[a]");
        assertThat(after(args, "-ss")).isEqualTo("10.00");
        assertThat(after(args, "-t")).isEqualTo("30.00");
        assertThat(args).containsSequence("-map", "0:v", "-map", "[a]", "-c:v", "copy", "-c:a", "aac", "-b:a", "128k");
        assertThat(args.indexOf(video.toString())).isLessThan(args.indexOf(dir.resolve("a.mp3").toString()));
        assertThat(Files.readString(video)).isEqualTo("con audio");
        assertThat(dir.resolve("v.mp4.audio.mp4")).doesNotExist();
    }

    @Test
    void ifTheAudioIsShorterTheFadesFollowTheAudio() throws Exception {
        Path video = video();
        durations(60, 12);
        produceTmp();
        assembler.addAudio(video, dir.resolve("a.mp3"), 3);
        // disponible = 12 − 3 = 9: fundidos de 3 s (un tercio) y de 3 s (tope), salida en 6
        assertThat(after(captured("audio"), "-filter_complex")).isEqualTo("[1:a]afade=t=in:d=1.50,afade=t=out:st=6.00:d=3.00[a]");
    }

    @Test
    void fadesAreAThirdOfAShortClip() throws Exception {
        Path video = video();
        durations(3, 100);
        produceTmp();
        assembler.addAudio(video, dir.resolve("a.mp3"), 0);
        assertThat(after(captured("audio"), "-filter_complex")).isEqualTo("[1:a]afade=t=in:d=1.00,afade=t=out:st=2.00:d=1.00[a]");
    }

    @Test
    void anAudioThatEndsBeforeTheStartKeepsTheVideoLength() throws Exception {
        Path video = video();
        durations(20, 5);
        produceTmp();
        assembler.addAudio(video, dir.resolve("a.mp3"), 8);
        assertThat(after(captured("audio"), "-filter_complex")).isEqualTo("[1:a]afade=t=in:d=1.50,afade=t=out:st=17.00:d=3.00[a]");
    }

    @Test
    void anAudioThatEndsExactlyAtTheStartAlsoKeepsTheVideoLength() throws Exception {
        Path video = video();
        durations(20, 8);
        produceTmp();
        assembler.addAudio(video, dir.resolve("a.mp3"), 8);
        assertThat(after(captured("audio"), "-filter_complex")).isEqualTo("[1:a]afade=t=in:d=1.50,afade=t=out:st=17.00:d=3.00[a]");
    }

    @Test
    void aLineBreakRightAtTheStartOfARelativePathIsAlsoRejected() {
        org.junit.jupiter.api.Assumptions.assumeFalse(System.getProperty("os.name").toLowerCase().contains("win"), "Windows no admite saltos de línea en una ruta");
        assertThatThrownBy(() -> assembler.concat(List.of(Path.of("\nescena.mp4")), dir.resolve("out.mp4")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> assembler.concat(List.of(Path.of("\rescena.mp4")), dir.resolve("out.mp4")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anUnknownVideoLengthUsesTheAudioAndNoLimit() throws Exception {
        Path video = video();
        durations(0, 20);
        produceTmp();
        assembler.addAudio(video, dir.resolve("a.mp3"), 5);
        List<String> args = captured("audio");
        assertThat(after(args, "-filter_complex")).isEqualTo("[1:a]afade=t=in:d=1.50,afade=t=out:st=12.00:d=3.00[a]");
        assertThat(args).doesNotContain("-t");
    }

    @Test
    void theTemporaryFileIsRemovedAndTheVideoKeptIfFfmpegFails() throws Exception {
        Path video = video();
        durations(10, 10);
        doAnswer(i -> {
            Files.writeString(Path.of(((List<String>) i.getArgument(1)).getLast()), "a medias");
            throw new IOException("falla");
        }).when(ffmpeg).run(eq("audio"), any(), any());
        assertThatThrownBy(() -> assembler.addAudio(video, dir.resolve("a.mp3"), 0)).isInstanceOf(IOException.class);
        assertThat(Files.readString(video)).isEqualTo("video");
        assertThat(dir.resolve("v.mp4.audio.mp4")).doesNotExist();
        verify(ffmpeg, never()).run(eq("scene"), any(), any());
    }
}
