package bubbling.client.audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

// 외부 링크를 yt-dlp -> ffmpeg PCM 파이프로 실시간 변환해 자바 SourceDataLine으로 재생
public final class ProcessBgmPlayer implements BgmPlayer {
    // 자바 표준 오디오 장치가 바로 재생할 수 있는 규격 (44.1kHz, 16비트, 2채널 스테레오)
    static final AudioFormat PCM_FORMAT = new AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED, 44100f, 16, 2, 4, 44100f, false);
    private static final int FRAME_SIZE = 4;
    private static final int CHUNK_BYTES = 4096;
    private static final int LINE_BUFFER_BYTES = 32768;
    private static final int MAX_STDERR_CHARS = 512;

    private static final class PlaybackContext {
        final long gen;
        final String url;
        volatile String title;
        volatile PlaybackState state = PlaybackState.LOADING;

        PlaybackContext(long gen, String url, String title) {
            this.gen = gen;
            this.url = url;
            this.title = title;
        }
    }

    private final BgmToolConfig toolConfig;
    // 곡 전환 / 정지 시 세대 번호를 올려 이전 백그라운드 스트림을 즉시 무효화
    private final AtomicLong generation = new AtomicLong();
    private final Object resourceLock = new Object();

    private Process ytDlpProcess;
    private Process ffmpegProcess;
    private SourceDataLine activeLine;
    private InputStream directAudioStream;
    private Thread shutdownHook;
    private volatile PlaybackContext currentContext;
    private volatile int volume = 50;
    private volatile boolean muted;
    private volatile boolean closed;
    private volatile Listener listener;

    public ProcessBgmPlayer(BgmToolConfig toolConfig) {
        this.toolConfig = Objects.requireNonNull(toolConfig);
    }

    @Override
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    // 새 URL 재생 요청 : 기존 재생 자원 종료 후 제목 조회 스레드와 오디오 파이프 스레드를 병렬 시작
    @Override
    public void play(String url) {
        if (closed) return;
        if (url == null || url.isBlank()) {
            stop();
            return;
        }
        String normalized = url.strip();
        long gen = generation.incrementAndGet();
        terminateActiveResources();

        PlaybackContext ctx = new PlaybackContext(gen, normalized, BgmTitleResolver.fallbackLabel(normalized));
        currentContext = ctx;
        emitState(new PlaybackInfo(normalized, ctx.title, PlaybackState.LOADING, null));

        Thread titleThread = new Thread(() -> {
            Optional<String> resolved = BgmTitleResolver.resolveTitle(normalized, toolConfig);
            if (resolved.isPresent() && !closed && generation.get() == gen && currentContext == ctx) {
                ctx.title = resolved.get();
                PlaybackState state = ctx.state;
                if (state == PlaybackState.LOADING || state == PlaybackState.PLAYING) {
                    emitState(new PlaybackInfo(normalized, ctx.title, state, null));
                }
            }
        }, "bgm-title-" + gen);
        titleThread.setDaemon(true);
        titleThread.start();

        Thread playThread = new Thread(() -> runPlayback(ctx), "bgm-play-" + gen);
        playThread.setDaemon(true);
        playThread.start();
    }

    @Override
    public void stop() {
        generation.incrementAndGet();
        currentContext = null;
        terminateActiveResources();
        emitState(PlaybackInfo.idle());
    }

    @Override
    public void setVolume(int percent) {
        volume = Math.clamp(percent, 0, 100);
    }

    @Override
    public int volume() {
        return volume;
    }

    @Override
    public void setMuted(boolean muted) {
        this.muted = muted;
    }

    @Override
    public boolean muted() {
        return muted;
    }

    @Override
    public void close() {
        closed = true;
        generation.incrementAndGet();
        currentContext = null;
        terminateActiveResources();
        removeShutdownHook();
    }

    // 16비트 PCM 샘플에 제곱 곡선 볼륨과 음소거 상태를 실시간 적용
    static void applyGain(byte[] pcm, int length, int volumePercent, boolean muted) {
        if (pcm == null || length <= 0) return;
        int limit = Math.min(length, pcm.length) & ~1;
        if (muted || volumePercent <= 0) {
            java.util.Arrays.fill(pcm, 0, limit, (byte) 0);
            return;
        }
        int clamped = Math.min(100, volumePercent);
        if (clamped == 100) return;

        double gain = Math.pow(clamped / 100.0, 2.0);
        for (int i = 0; i + 1 < limit; i += 2) {
            short sample = (short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8));
            int scaled = (int) Math.round(sample * gain);
            if (scaled > Short.MAX_VALUE) scaled = Short.MAX_VALUE;
            else if (scaled < Short.MIN_VALUE) scaled = Short.MIN_VALUE;
            pcm[i] = (byte) (scaled & 0xFF);
            pcm[i + 1] = (byte) ((scaled >> 8) & 0xFF);
        }
    }

    // URL 유형에 따라 직접 오디오(ffmpeg/WAV) 또는 yt-dlp -> ffmpeg 파이프라인 실행
    private void runPlayback(PlaybackContext ctx) {
        Process ytDlp = null;
        Process ffmpeg = null;
        StringBuilder ytErr = new StringBuilder();
        StringBuilder ffErr = new StringBuilder();
        try {
            if (!isActive(ctx.gen)) return;

            // 1단계 : 직접 음원 링크는 yt-dlp 없이 바로 ffmpeg 또는 자바 WAV 디코더로 재생
            Optional<Path> ffmpegPath = toolConfig.resolveFfmpeg();
            if (BgmToolConfig.isDirectAudioUrl(ctx.url)) {
                if (ffmpegPath.isEmpty()) {
                    if (BgmToolConfig.isDirectWavUrl(ctx.url)) {
                        playDirectWav(ctx);
                        return;
                    }
                    fail(ctx, toolConfig.missingToolGuidance(false, true));
                    return;
                }
                ensureShutdownHook();
                ffmpeg = startFfmpegDirect(ffmpegPath.get(), ctx.url);
                registerProcesses(ctx.gen, null, ffmpeg);
                if (!isActive(ctx.gen)) return;
                drainStderrAsync(ffmpeg.getErrorStream(), ffErr, "bgm-ffmpeg-err-" + ctx.gen);
                long bytesPlayed = streamPcmToSpeaker(ctx, ffmpeg.getInputStream());
                finishProcessPlayback(ctx, null, ffmpeg, bytesPlayed, ytErr, ffErr);
                return;
            }

            Optional<Path> ytDlpPath = toolConfig.resolveYtDlp();
            if (ytDlpPath.isEmpty() || ffmpegPath.isEmpty()) {
                fail(ctx, toolConfig.missingToolGuidance(ytDlpPath.isEmpty(), ffmpegPath.isEmpty()));
                return;
            }

            // 2단계 : 유튜브 등 외부 링크는 yt-dlp 표준 출력을 ffmpeg 표준 입력으로 실시간 파이핑
            ensureShutdownHook();
            ytDlp = startYtDlp(ytDlpPath.get(), ctx.url);
            ffmpeg = startFfmpegPipe(ffmpegPath.get());
            registerProcesses(ctx.gen, ytDlp, ffmpeg);
            if (!isActive(ctx.gen)) return;

            drainStderrAsync(ytDlp.getErrorStream(), ytErr, "bgm-ytdlp-err-" + ctx.gen);
            drainStderrAsync(ffmpeg.getErrorStream(), ffErr, "bgm-ffmpeg-err-" + ctx.gen);
            pumpStreamAsync(ytDlp.getInputStream(), ffmpeg.getOutputStream(), "bgm-pipe-" + ctx.gen);

            long bytesPlayed = streamPcmToSpeaker(ctx, ffmpeg.getInputStream());
            finishProcessPlayback(ctx, ytDlp, ffmpeg, bytesPlayed, ytErr, ffErr);
        } catch (LineUnavailableException e) {
            if (isActive(ctx.gen)) {
                fail(ctx, "오디오 출력 장치를 사용할 수 없어요.");
            }
        } catch (UnsupportedAudioFileException e) {
            if (isActive(ctx.gen)) {
                fail(ctx, "지원하지 않는 오디오 형식이에요.");
            }
        } catch (IOException | RuntimeException e) {
            if (isActive(ctx.gen)) {
                fail(ctx, "배경음악을 불러오지 못했어요: " + summarizeFailure(e.getMessage(), ytErr, ffErr));
            }
        } finally {
            terminateIfCurrentGeneration(ctx.gen);
        }
    }

    private void playDirectWav(PlaybackContext ctx)
            throws IOException, UnsupportedAudioFileException, LineUnavailableException {
        try (AudioInputStream raw = AudioSystem.getAudioInputStream(URI.create(ctx.url).toURL());
             AudioInputStream pcm = AudioSystem.getAudioInputStream(PCM_FORMAT, raw)) {
            synchronized (resourceLock) {
                if (!isActive(ctx.gen)) return;
                directAudioStream = pcm;
            }
            long bytesPlayed = streamPcmToSpeaker(ctx, pcm);
            if (!isActive(ctx.gen)) return;
            if (bytesPlayed <= 0) {
                fail(ctx, "오디오 스트림에서 재생할 데이터를 읽지 못했어요.");
            } else {
                completeTrack(ctx);
            }
        }
    }

    // PCM 스트림을 4바이트 프레임 경계에 맞춰 정렬(carry)하고 볼륨을 적용해 스피커로 출력
    private long streamPcmToSpeaker(PlaybackContext ctx, InputStream pcmStream)
            throws IOException, LineUnavailableException {
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, PCM_FORMAT);
        if (!AudioSystem.isLineSupported(info)) {
            throw new LineUnavailableException("PCM output line unsupported");
        }
        SourceDataLine line = (SourceDataLine) AudioSystem.getLine(info);
        line.open(PCM_FORMAT, LINE_BUFFER_BYTES);
        synchronized (resourceLock) {
            if (!isActive(ctx.gen)) {
                line.close();
                return 0L;
            }
            activeLine = line;
        }
        line.start();

        byte[] readBuf = new byte[CHUNK_BYTES];
        byte[] outBuf = new byte[CHUNK_BYTES + FRAME_SIZE];
        byte[] carry = new byte[FRAME_SIZE];
        int carryLen = 0;
        long totalPlayed = 0L;

        while (isActive(ctx.gen)) {
            int read = pcmStream.read(readBuf);
            if (read < 0) break;
            if (read == 0) continue;

            // 이전 읽기에서 남은 자투리 바이트(carry)를 앞에 붙여 프레임 경계 깨짐(잡음) 방지
            System.arraycopy(carry, 0, outBuf, 0, carryLen);
            System.arraycopy(readBuf, 0, outBuf, carryLen, read);
            int available = carryLen + read;
            int aligned = available - (available % FRAME_SIZE);
            carryLen = available - aligned;
            if (carryLen > 0) {
                System.arraycopy(outBuf, aligned, carry, 0, carryLen);
            }
            if (aligned <= 0) continue;

            if (totalPlayed == 0 && isActive(ctx.gen)) {
                ctx.state = PlaybackState.PLAYING;
                emitState(new PlaybackInfo(ctx.url, ctx.title, PlaybackState.PLAYING, null));
            }
            applyGain(outBuf, aligned, volume, muted);
            line.write(outBuf, 0, aligned);
            totalPlayed += aligned;
        }

        if (totalPlayed > 0 && isActive(ctx.gen)) {
            line.drain();
        }
        return totalPlayed;
    }

    private void finishProcessPlayback(PlaybackContext ctx, Process ytDlp, Process ffmpeg,
                                       long bytesPlayed, StringBuilder ytErr, StringBuilder ffErr) {
        Integer ytExit = waitExitCode(ytDlp);
        Integer ffExit = waitExitCode(ffmpeg);
        if (!isActive(ctx.gen)) return;

        if (bytesPlayed <= 0 || ((ytExit != null && ytExit != 0) && (ffExit != null && ffExit != 0))) {
            fail(ctx, summarizeFailure(null, ytErr, ffErr));
            return;
        }
        completeTrack(ctx);
    }

    private void completeTrack(PlaybackContext ctx) {
        if (!isActive(ctx.gen)) return;
        ctx.state = PlaybackState.IDLE;
        currentContext = null;
        emitState(PlaybackInfo.idle());
        Listener target = listener;
        if (target != null) {
            target.onTrackEnded(ctx.url);
        }
    }

    private void fail(PlaybackContext ctx, String detail) {
        if (!isActive(ctx.gen)) return;
        ctx.state = PlaybackState.ERROR;
        emitState(new PlaybackInfo(ctx.url, ctx.title, PlaybackState.ERROR, detail));
    }

    private boolean isActive(long gen) {
        return !closed && generation.get() == gen;
    }

    private void emitState(PlaybackInfo info) {
        Listener target = listener;
        if (target != null) {
            target.onStateChanged(info);
        }
    }

    private void registerProcesses(long gen, Process ytDlp, Process ffmpeg) {
        synchronized (resourceLock) {
            if (!isActive(gen)) {
                destroyProcess(ffmpeg);
                destroyProcess(ytDlp);
                return;
            }
            ytDlpProcess = ytDlp;
            ffmpegProcess = ffmpeg;
        }
    }

    private void terminateIfCurrentGeneration(long gen) {
        if (generation.get() == gen) {
            terminateActiveResources();
        }
    }

    // 열려 있는 오디오 출력 라인과 하위 프로세스(ffmpeg/yt-dlp)를 즉시 정리
    private void terminateActiveResources() {
        SourceDataLine line;
        Process ytDlp;
        Process ffmpeg;
        InputStream stream;
        synchronized (resourceLock) {
            line = activeLine;
            ytDlp = ytDlpProcess;
            ffmpeg = ffmpegProcess;
            stream = directAudioStream;
            activeLine = null;
            ytDlpProcess = null;
            ffmpegProcess = null;
            directAudioStream = null;
        }
        if (line != null) {
            try {
                line.stop();
                line.flush();
            } catch (RuntimeException ignored) {
                // Ignore line state errors while closing.
            }
            try {
                line.close();
            } catch (RuntimeException ignored) {
                // Ignore close failures.
            }
        }
        if (stream != null) {
            try {
                stream.close();
            } catch (IOException | RuntimeException ignored) {
                // Ignore stream close failures.
            }
        }
        destroyProcess(ffmpeg);
        destroyProcess(ytDlp);
    }

    // JVM 비정상/강제 종료 시에도 백그라운드 외부 프로세스가 남지 않도록 셧다운 훅 등록
    private void ensureShutdownHook() {
        synchronized (resourceLock) {
            if (shutdownHook != null || closed) return;
            Thread hook = new Thread(this::terminateActiveResources, "bgm-shutdown");
            shutdownHook = hook;
            try {
                Runtime.getRuntime().addShutdownHook(hook);
            } catch (IllegalStateException ignored) {
                shutdownHook = null;
            }
        }
    }

    private void removeShutdownHook() {
        Thread hook;
        synchronized (resourceLock) {
            hook = shutdownHook;
            shutdownHook = null;
        }
        if (hook != null) {
            try {
                Runtime.getRuntime().removeShutdownHook(hook);
            } catch (IllegalStateException ignored) {
                // JVM is already shutting down.
            }
        }
    }

    private static Process startYtDlp(Path ytDlp, String url) throws IOException {
        return new ProcessBuilder(
                ytDlp.toString(),
                "--no-playlist",
                "--no-warnings",
                "-f", "bestaudio/best",
                "-o", "-",
                url)
                .start();
    }

    private static Process startFfmpegPipe(Path ffmpeg) throws IOException {
        return new ProcessBuilder(
                ffmpeg.toString(),
                "-hide_banner",
                "-loglevel", "error",
                "-i", "pipe:0",
                "-vn",
                "-f", "s16le",
                "-acodec", "pcm_s16le",
                "-ar", "44100",
                "-ac", "2",
                "pipe:1")
                .start();
    }

    private static Process startFfmpegDirect(Path ffmpeg, String url) throws IOException {
        return new ProcessBuilder(
                ffmpeg.toString(),
                "-hide_banner",
                "-loglevel", "error",
                "-reconnect", "1",
                "-reconnect_streamed", "1",
                "-reconnect_delay_max", "5",
                "-i", url,
                "-vn",
                "-f", "s16le",
                "-acodec", "pcm_s16le",
                "-ar", "44100",
                "-ac", "2",
                "pipe:1")
                .start();
    }

    private static void pumpStreamAsync(InputStream source, OutputStream sink, String name) {
        Thread thread = new Thread(() -> {
            byte[] buffer = new byte[8192];
            try (source; sink) {
                int n;
                while ((n = source.read(buffer)) >= 0) {
                    if (n == 0) continue;
                    sink.write(buffer, 0, n);
                    sink.flush();
                }
            } catch (IOException ignored) {
                // Expected when downstream stops or process terminates early.
            }
        }, name);
        thread.setDaemon(true);
        thread.start();
    }

    private static void drainStderrAsync(InputStream stderr, StringBuilder sink, String name) {
        Thread thread = new Thread(() -> {
            byte[] buffer = new byte[512];
            try (stderr) {
                int n;
                while ((n = stderr.read(buffer)) >= 0) {
                    if (n == 0) continue;
                    synchronized (sink) {
                        if (sink.length() < MAX_STDERR_CHARS) {
                            String chunk = new String(buffer, 0, n, StandardCharsets.UTF_8);
                            int remaining = MAX_STDERR_CHARS - sink.length();
                            sink.append(chunk, 0, Math.min(chunk.length(), remaining));
                        }
                    }
                }
            } catch (IOException ignored) {
                // Stream closed with process exit.
            }
        }, name);
        thread.setDaemon(true);
        thread.start();
    }

    private static Integer waitExitCode(Process process) {
        if (process == null) return null;
        try {
            if (process.waitFor(2, TimeUnit.SECONDS)) {
                return process.exitValue();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return null;
    }

    private static void destroyProcess(Process process) {
        if (process == null) return;
        try {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
        } catch (RuntimeException ignored) {
            // Ignore errors inspecting child processes.
        }
        try {
            process.destroyForcibly();
        } catch (RuntimeException ignored) {
            // Ignore termination failures.
        }
    }

    private static String summarizeFailure(String directMessage, StringBuilder ytErr, StringBuilder ffErr) {
        String yt = readBounded(ytErr);
        String ff = readBounded(ffErr);
        String raw = !yt.isBlank() ? yt : !ff.isBlank() ? ff : Objects.toString(directMessage, "");
        if (raw.isBlank()) {
            return "링크에서 오디오를 불러오지 못했어요. URL과 네트워크 상태를 확인해 주세요.";
        }
        int newline = raw.indexOf('\n');
        String firstLine = (newline >= 0 ? raw.substring(0, newline) : raw).strip();
        if (firstLine.length() > 140) {
            firstLine = firstLine.substring(0, 139) + "…";
        }
        return "오디오를 재생하지 못했어요. (" + firstLine + ")";
    }

    private static String readBounded(StringBuilder sink) {
        synchronized (sink) {
            return sink.toString().strip();
        }
    }
}
