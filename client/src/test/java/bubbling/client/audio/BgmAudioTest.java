package bubbling.client.audio;

import bubbling.client.ui.model.UiSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BgmAudioTest {
    @Test
    void resolvesExecutablesInPriorityOrderAndDetectsDirectAudioUrls(@TempDir Path temp) throws Exception {
        Path bundled = temp.resolve("bundled");
        Path pathDir = temp.resolve("path");
        Files.createDirectories(bundled);
        Files.createDirectories(pathDir);

        Path explicitYtDlp = Files.createFile(temp.resolve("custom-ytdlp.exe"));
        Path bundledYtDlp = Files.createFile(bundled.resolve("yt-dlp.exe"));
        Path pathYtDlp = Files.createFile(pathDir.resolve("yt-dlp.exe"));
        Path bundledFfmpeg = Files.createFile(bundled.resolve("ffmpeg.exe"));
        Path pathFfmpeg = Files.createFile(pathDir.resolve("ffmpeg.exe"));
        for (Path p : List.of(explicitYtDlp, bundledYtDlp, pathYtDlp, bundledFfmpeg, pathFfmpeg)) {
            p.toFile().setExecutable(true);
        }

        var withExplicit = new BgmToolConfig(explicitYtDlp, null, List.of(bundled), pathDir.toString());
        assertEquals(explicitYtDlp.toAbsolutePath().normalize(), withExplicit.resolveYtDlp().orElseThrow());
        assertEquals(bundledFfmpeg.toAbsolutePath().normalize(), withExplicit.resolveFfmpeg().orElseThrow());

        var fromPathOnly = new BgmToolConfig(null, null, List.of(temp.resolve("missing")), pathDir.toString());
        assertEquals(pathYtDlp.toAbsolutePath().normalize(), fromPathOnly.resolveYtDlp().orElseThrow());
        assertEquals(pathFfmpeg.toAbsolutePath().normalize(), fromPathOnly.resolveFfmpeg().orElseThrow());

        var missing = new BgmToolConfig(null, null, List.of(), "");
        String guidance = missing.missingToolGuidance(true, true);
        assertTrue(guidance.contains("yt-dlp"));
        assertTrue(guidance.contains("ffmpeg"));
        assertTrue(guidance.contains("tools"));

        assertTrue(BgmToolConfig.isDirectAudioUrl("https://cdn.example.com/music/theme.mp3?token=abc"));
        assertTrue(BgmToolConfig.isDirectWavUrl("https://cdn.example.com/sound.wav#loop"));
        assertFalse(BgmToolConfig.isDirectAudioUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"));
    }

    @Test
    void extractsReadableFallbackLabelsAndParsesYouTubeOEmbedJson() {
        assertEquals("재생 중인 음악 없음", BgmTitleResolver.fallbackLabel(null));
        assertEquals("재생 중인 음악 없음", BgmTitleResolver.fallbackLabel("   "));
        assertEquals("YouTube (dQw4w9WgXcQ)",
                BgmTitleResolver.fallbackLabel("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=RD1"));
        assertEquals("YouTube (abc123XYZ)",
                BgmTitleResolver.fallbackLabel("https://youtu.be/abc123XYZ?si=share"));
        assertEquals("YouTube (short99)",
                BgmTitleResolver.fallbackLabel("https://youtube.com/shorts/short99"));
        assertEquals("chill theme",
                BgmTitleResolver.fallbackLabel("https://example.org/bgm/chill%20theme.mp3?v=2"));

        assertEquals("Lofi Coding Radio",
                BgmTitleResolver.parseOEmbedTitle("{\"title\":\"  Lofi Coding Radio  \",\"author_name\":\"Studio\"}")
                        .orElseThrow());
        assertTrue(BgmTitleResolver.parseOEmbedTitle("not-json").isEmpty());
        assertTrue(BgmTitleResolver.parseOEmbedTitle("{\"title\":\"   \"}").isEmpty());
    }

    @Test
    void scalesLittleEndianPcmSamplesWithMuteAndVolumeCurve() {
        short[] samples = {10_000, -10_000, Short.MAX_VALUE, Short.MIN_VALUE};

        byte[] full = encodeSamples(samples);
        ProcessBgmPlayer.applyGain(full, full.length, 100, false);
        assertArrayEquals(samples, decodeSamples(full));

        byte[] half = encodeSamples(samples);
        ProcessBgmPlayer.applyGain(half, half.length, 50, false);
        assertArrayEquals(new short[] {2500, -2500, 8192, -8192}, decodeSamples(half));

        byte[] muted = encodeSamples(samples);
        ProcessBgmPlayer.applyGain(muted, muted.length, 90, true);
        assertArrayEquals(new short[] {0, 0, 0, 0}, decodeSamples(muted));

        byte[] zeroVolume = encodeSamples(samples);
        ProcessBgmPlayer.applyGain(zeroVolume, zeroVolume.length, 0, false);
        assertArrayEquals(new short[] {0, 0, 0, 0}, decodeSamples(zeroVolume));
    }

    @Test
    void normalizesAndValidatesExternalMusicUrls() {
        assertNull(UiSession.normalizeMusicUrl(null));
        assertNull(UiSession.normalizeMusicUrl("   "));
        assertEquals("https://youtu.be/track1", UiSession.normalizeMusicUrl("  https://youtu.be/track1 \n"));
        assertEquals("http://example.com/bgm.mp3", UiSession.normalizeMusicUrl("http://example.com/bgm.mp3"));

        assertThrows(IllegalArgumentException.class, () -> UiSession.normalizeMusicUrl("track.mp3"));
        assertThrows(IllegalArgumentException.class, () -> UiSession.normalizeMusicUrl("javascript:alert(1)"));
        assertThrows(IllegalArgumentException.class, () -> UiSession.normalizeMusicUrl("https://"));
        assertThrows(IllegalArgumentException.class, () -> UiSession.normalizeMusicUrl("https://exa mple.com/a"));
    }

    private static byte[] encodeSamples(short[] samples) {
        byte[] bytes = new byte[samples.length * 2];
        for (int i = 0; i < samples.length; i++) {
            bytes[i * 2] = (byte) (samples[i] & 0xFF);
            bytes[i * 2 + 1] = (byte) ((samples[i] >> 8) & 0xFF);
        }
        return bytes;
    }

    private static short[] decodeSamples(byte[] bytes) {
        short[] samples = new short[bytes.length / 2];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = (short) ((bytes[i * 2] & 0xFF) | (bytes[i * 2 + 1] << 8));
        }
        return samples;
    }
}
