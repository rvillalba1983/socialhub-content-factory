package com.socialhub.tools.adapter.out.ffmpeg;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.socialhub.platform.AppPaths;
import com.socialhub.platform.SocialHubProperties;
import com.socialhub.platform.observability.ExternalCalls;
import com.socialhub.platform.process.ProcessFailedException;
import com.socialhub.platform.process.SafeProcess;
import com.socialhub.tools.domain.ProbedVideo;
import com.socialhub.tools.domain.ToolCheck;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.io.TempDir;

/**
 * FFmpeg y ffprobe, con programas falsos (scripts de sh que imprimen lo que se les deja en «out» y terminan con «code»):
 * qué se les pide, cómo se interpreta lo que contestan y qué pasa cuando fallan. No usa el FFmpeg incluido.
 */
class FfmpegToolUnitTest {

    @TempDir Path dir;
    private Path bin;
    private FfmpegTool tool;

    @BeforeEach
    void fakeTools() throws Exception {
        Assumptions.assumeTrue(Files.isExecutable(Path.of("/bin/sh")));
        bin = Files.createDirectories(dir.resolve("bin"));
        String script = "#!/bin/sh\nd=$(dirname \"$0\")\necho \"$@\" > \"$d/args\"\ncat \"$d/out\"\nexit $(cat \"$d/code\" 2>/dev/null || echo 0)\n";
        for (String name : new String[] {"ffmpeg", "ffprobe"}) {
            Path file = Files.writeString(bin.resolve(name), script);
            assertThat(file.toFile().setExecutable(true)).isTrue();
        }
        out("");
        AppPaths paths = new AppPaths(new SocialHubProperties(dir.resolve("datos").toString(), null, null, null));
        tool = new FfmpegTool(new SafeProcess(ExternalCalls.unobserved()), paths) {
            @Override public synchronized Path executable() { return bin.resolve("ffmpeg"); }
        };
    }

    private void out(String text) throws Exception {
        Files.writeString(bin.resolve("out"), text);
    }

    private void code(int code) throws Exception {
        Files.writeString(bin.resolve("code"), Integer.toString(code));
    }

    @Test
    void describesItself() {
        assertThat(tool.id()).isEqualTo("ffmpeg");
        assertThat(tool.name()).isEqualTo("FFmpeg");
        assertThat(tool.description()).isEqualTo("Vídeo: recorte, compresión, montaje y audio");
        assertThat(tool.license()).isEqualTo("GPL (incluido con la aplicación)");
        assertThat(tool.capabilities()).containsExactly("reel", "clip", "comprimir");
    }

    @Test
    void ffprobeSitsNextToFfmpeg() {
        assertThat(tool.ffprobe()).isEqualTo(bin.resolve("ffprobe"));
    }

    @Test
    void runPassesTheArgumentsToFfmpegAndReturnsItsOutput() throws Exception {
        out("listo\n");
        assertThat(tool.run("encode", List.of("-i", "a b.mp4", "-y"), Duration.ofSeconds(10)).output()).isEqualTo("listo\n");
        assertThat(Files.readString(bin.resolve("args")).trim()).isEqualTo("-i a b.mp4 -y");
    }

    // ------------------------------------------------------------- duración

    @Test
    void theDurationIsTheFirstLineOfFfprobeAsANumber() throws Exception {
        out("12.5\n");
        assertThat(tool.probeDuration(Path.of("/x/audio.mp3"))).isEqualTo(12.5);
        assertThat(Files.readString(bin.resolve("args")).trim())
                .isEqualTo("-v error -show_entries format=duration -of csv=p=0 /x/audio.mp3");
        out("3.0\nN/A\n");
        assertThat(tool.probeDuration(Path.of("a"))).isEqualTo(3.0);
    }

    @Test
    void anEmptyOrUnreadableDurationIsZero() throws Exception {
        out("");
        assertThat(tool.probeDuration(Path.of("a"))).isZero();
        out("   \n");
        assertThat(tool.probeDuration(Path.of("a"))).isZero();
        out("N/A\n");
        assertThat(tool.probeDuration(Path.of("a"))).isZero();
    }

    @Test
    void aFailingFfprobeIsNotHiddenWhenAskingForTheDuration() throws Exception {
        code(1);
        assertThatThrownBy(() -> tool.probeDuration(Path.of("a"))).isInstanceOf(ProcessFailedException.class);
    }

    // ------------------------------------------------------------- vídeo

    private ProbedVideo probe(String ffprobeOutput) throws Exception {
        out(ffprobeOutput);
        return tool.probeVideo(Path.of("v.mp4"), Duration.ofSeconds(10)).orElseThrow();
    }

    @Test
    void theSizeComesFromWidthAndHeight() throws Exception {
        assertThat(probe("width=1920\nheight=1080\n")).isEqualTo(new ProbedVideo(true, true, 1920, 1080));
        assertThat(Files.readString(bin.resolve("args")).trim()).isEqualTo("-v error -select_streams v:0 -show_entries "
                + "stream=width,height:stream_tags=rotate:stream_side_data=rotation -of default=nw=1 v.mp4");
    }

    @Test
    void aRotationOfNinetyDegreesSwapsWidthAndHeight() throws Exception {
        assertThat(probe("width=1920\nheight=1080\nTAG:rotate=90\n")).isEqualTo(new ProbedVideo(true, true, 1080, 1920));
        assertThat(probe("width=1920\nheight=1080\nrotation=-90\n")).isEqualTo(new ProbedVideo(true, true, 1080, 1920));
        assertThat(probe("width=1920\nheight=1080\nrotation=270\n")).isEqualTo(new ProbedVideo(true, true, 1080, 1920));
        assertThat(probe("width=1920\nheight=1080\nrotation=180\n")).isEqualTo(new ProbedVideo(true, true, 1920, 1080));
        assertThat(probe("width=1920\nheight=1080\nrotation=44\n")).isEqualTo(new ProbedVideo(true, true, 1920, 1080));
        assertThat(probe("width=1920\nheight=1080\nrotation=46\n")).isEqualTo(new ProbedVideo(true, true, 1080, 1920));
    }

    @Test
    void theFirstValueOfEachKeyWinsAndALaterRotationFillsAZeroOne() throws Exception {
        assertThat(probe("width=100\nwidth=200\nheight=50\nheight=60\n")).isEqualTo(new ProbedVideo(true, true, 100, 50));
        assertThat(probe("width=100\nheight=50\nTAG:rotate=90\nrotation=0\n")).isEqualTo(new ProbedVideo(true, true, 50, 100));
        assertThat(probe("width=100\nheight=50\nTAG:rotate=0\nrotation=90\n")).isEqualTo(new ProbedVideo(true, true, 50, 100));
        assertThat(probe("width=100\nheight=50\nrotation=180\nrotation=90\n")).isEqualTo(new ProbedVideo(true, true, 100, 50));
    }

    @Test
    void unreadableValuesLinesWithoutEqualsAndOtherKeysAreIgnored() throws Exception {
        assertThat(probe("hola\nwidth=N/A\nheight=50\ncodec=h264\nwidth = 100 \n")).isEqualTo(new ProbedVideo(true, true, 100, 50));
        assertThat(probe("width=0\nheight=50\n")).isEqualTo(new ProbedVideo(true, false, 0, 0));
        assertThat(probe("width=100\nheight=0\n")).isEqualTo(new ProbedVideo(true, false, 0, 0));
        assertThat(probe("")).isEqualTo(new ProbedVideo(true, false, 0, 0));
    }

    @Test
    void aFileFfprobeCannotReadIsNotReadable() throws Exception {
        code(1);
        assertThat(tool.probeVideo(Path.of("v.mp4"), Duration.ofSeconds(10))).contains(new ProbedVideo(false, false, 0, 0));
    }

    @Test
    void ifItCannotBeLaunchedOrTimesOutNothingIsKnown() throws Exception {
        Files.delete(bin.resolve("ffprobe"));
        assertThat(tool.probeVideo(Path.of("v.mp4"), Duration.ofSeconds(10))).isEqualTo(Optional.empty());
        Path slow = Files.writeString(bin.resolve("ffprobe"), "#!/bin/sh\nsleep 30\n");
        assertThat(slow.toFile().setExecutable(true)).isTrue();
        assertThat(tool.probeVideo(Path.of("v.mp4"), Duration.ofSeconds(1))).isEqualTo(Optional.empty());
    }

    // ------------------------------------------------------------- comprobación

    @Test
    void theCheckPassesWithH264AndShowsTheFirstLineWithoutCopyright() throws Exception {
        out("ffmpeg version 7.1 Copyright (c) 2000-2025 the FFmpeg developers\nconfiguration: --enable-gpl --enable-libx264\n");
        assertThat(tool.check()).isEqualTo(new ToolCheck(true, "ffmpeg version 7.1"));
        assertThat(Files.readString(bin.resolve("args")).trim()).isEqualTo("-hide_banner -version");
    }

    @Test
    void withoutH264TheCheckFailsAndSaysSo() throws Exception {
        out("ffmpeg version 7.1\nconfiguration: --enable-gpl\n");
        assertThat(tool.check()).isEqualTo(new ToolCheck(false, "ffmpeg version 7.1 · sin H.264"));
        out("");
        assertThat(tool.check()).isEqualTo(new ToolCheck(false, "FFmpeg · sin H.264"));
    }

    @Test
    void aFailingFfmpegMakesTheCheckFailWithoutThrowing() throws Exception {
        code(2);
        assertThat(tool.check()).isEqualTo(new ToolCheck(false, "No funciona: ffmpeg terminó con código 2"));
    }
}
