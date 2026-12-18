package bubbling.client.audio;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

// 실행 경로 번들 폴더, 설정 파일, 환경변수, OS PATH 순으로 yt-dlp / ffmpeg 실행 파일 탐색
public final class BgmToolConfig {
    public static final String PROP_YTDLP = "bubbling.ytdlp.path";
    public static final String PROP_FFMPEG = "bubbling.ffmpeg.path";
    public static final String ENV_YTDLP = "BUBBLING_YTDLP_PATH";
    public static final String ENV_FFMPEG = "BUBBLING_FFMPEG_PATH";
    private static final String PROPS_YTDLP = "bgm.ytdlp.path";
    private static final String PROPS_FFMPEG = "bgm.ffmpeg.path";

    private static final Set<String> DIRECT_AUDIO_EXTENSIONS = Set.of(
            ".mp3", ".wav", ".ogg", ".flac", ".m4a", ".aac", ".opus", ".webm");

    private final Path ytDlpOverride;
    private final Path ffmpegOverride;
    private final List<Path> bundledDirs;
    private final String pathEnv;
    private final Properties clientProperties;
    private final boolean windows;

    public BgmToolConfig() {
        this(null, null);
    }

    public BgmToolConfig(Path ytDlpOverride, Path ffmpegOverride) {
        this(ytDlpOverride, ffmpegOverride, defaultBundledDirs(), System.getenv("PATH"),
                loadClientProperties(), isWindowsOs());
    }

    BgmToolConfig(Path ytDlpOverride, Path ffmpegOverride, List<Path> bundledDirs, String pathEnv) {
        this(ytDlpOverride, ffmpegOverride, bundledDirs, pathEnv, new Properties(), isWindowsOs());
    }

    BgmToolConfig(Path ytDlpOverride, Path ffmpegOverride, List<Path> bundledDirs,
                  String pathEnv, Properties clientProperties, boolean windows) {
        this.ytDlpOverride = ytDlpOverride;
        this.ffmpegOverride = ffmpegOverride;
        this.bundledDirs = bundledDirs == null ? List.of() : List.copyOf(bundledDirs);
        this.pathEnv = pathEnv;
        this.clientProperties = clientProperties == null ? new Properties() : clientProperties;
        this.windows = windows;
    }

    public static BgmToolConfig defaults() {
        return new BgmToolConfig();
    }

    public Optional<Path> resolveYtDlp() {
        return resolveExecutable(ytDlpOverride, PROP_YTDLP, ENV_YTDLP, PROPS_YTDLP, "yt-dlp");
    }

    public Optional<Path> resolveFfmpeg() {
        return resolveExecutable(ffmpegOverride, PROP_FFMPEG, ENV_FFMPEG, PROPS_FFMPEG, "ffmpeg");
    }

    // 미설치 도구 안내 문구 생성 (번들 폴더 또는 설치 명령 안내)
    public String missingToolGuidance(boolean needsYtDlp, boolean needsFfmpeg) {
        List<String> missing = new ArrayList<>();
        if (needsYtDlp) missing.add("yt-dlp");
        if (needsFfmpeg) missing.add("ffmpeg");
        if (missing.isEmpty()) {
            return "배경음악 재생 도구를 찾을 수 없어요.";
        }
        String joined = String.join(", ", missing);
        String bundleFolder = windows ? "tools/windows/" : "tools/";
        if (windows) {
            return joined + " 실행 파일을 찾을 수 없어 배경음악을 재생할 수 없어요.\n"
                    + "실행 경로의 " + bundleFolder + " 폴더에 넣거나 "
                    + "'winget install yt-dlp.yt-dlp Gyan.FFmpeg' 실행 후 앱을 다시 시작해 주세요.";
        }
        return joined + " 실행 파일을 찾을 수 없어 배경음악을 재생할 수 없어요.\n"
                + "실행 경로의 " + bundleFolder + " 폴더 또는 OS PATH에 설치한 뒤 다시 시도해 주세요.";
    }

    // 직접 오디오 파일 URL 여부를 확장자로 판별해 yt-dlp 단계 생략 가능 여부 결정
    public static boolean isDirectAudioUrl(String url) {
        String path = extractPath(url);
        if (path == null) return false;
        String lower = path.toLowerCase(Locale.ROOT);
        for (String ext : DIRECT_AUDIO_EXTENSIONS) {
            if (lower.endsWith(ext)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isDirectWavUrl(String url) {
        String path = extractPath(url);
        return path != null && path.toLowerCase(Locale.ROOT).endsWith(".wav");
    }

    // 우선순위 탐색 : 명시 경로 -> JVM 프로퍼티 -> 환경변수 -> client.properties -> 번들 tools/ -> OS PATH
    private Optional<Path> resolveExecutable(Path explicitOverride, String systemProperty, String envVar,
                                             String clientPropertyKey, String baseName) {
        Optional<Path> direct = checkExplicitPath(explicitOverride);
        if (direct.isPresent()) return direct;

        direct = checkConfiguredString(System.getProperty(systemProperty), baseName);
        if (direct.isPresent()) return direct;

        direct = checkConfiguredString(System.getenv(envVar), baseName);
        if (direct.isPresent()) return direct;

        direct = checkConfiguredString(clientProperties.getProperty(clientPropertyKey), baseName);
        if (direct.isPresent()) return direct;

        for (Path dir : bundledDirs) {
            Optional<Path> found = findInDirectory(dir, baseName);
            if (found.isPresent()) return found;
        }

        if (pathEnv != null && !pathEnv.isBlank()) {
            String separator = windows ? ";" : java.io.File.pathSeparator;
            for (String entry : pathEnv.split(java.util.regex.Pattern.quote(separator))) {
                if (entry == null || entry.isBlank()) continue;
                try {
                    Optional<Path> found = findInDirectory(Path.of(entry.strip()), baseName);
                    if (found.isPresent()) return found;
                } catch (RuntimeException ignored) {
                    // Skip malformed PATH entries safely.
                }
            }
        }
        return Optional.empty();
    }

    private Optional<Path> checkExplicitPath(Path candidate) {
        if (candidate == null) return Optional.empty();
        Path normalized = candidate.toAbsolutePath().normalize();
        if (Files.isRegularFile(normalized) && isExecutableCandidate(normalized)) {
            return Optional.of(normalized);
        }
        return Optional.empty();
    }

    private Optional<Path> checkConfiguredString(String raw, String baseName) {
        if (raw == null || raw.isBlank()) return Optional.empty();
        try {
            Path path = Path.of(raw.strip()).toAbsolutePath().normalize();
            if (Files.isDirectory(path)) {
                return findInDirectory(path, baseName);
            }
            if (Files.isRegularFile(path) && isExecutableCandidate(path)) {
                return Optional.of(path);
            }
        } catch (RuntimeException ignored) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    private Optional<Path> findInDirectory(Path dir, String baseName) {
        if (dir == null || !Files.isDirectory(dir)) return Optional.empty();
        for (String name : candidateNames(baseName)) {
            Path file = dir.resolve(name).toAbsolutePath().normalize();
            if (Files.isRegularFile(file) && isExecutableCandidate(file)) {
                return Optional.of(file);
            }
        }
        return Optional.empty();
    }

    private List<String> candidateNames(String baseName) {
        if (windows) {
            return List.of(baseName + ".exe", baseName + ".cmd", baseName + ".bat", baseName);
        }
        return List.of(baseName);
    }

    private boolean isExecutableCandidate(Path path) {
        return windows || Files.isExecutable(path);
    }

    private static String extractPath(String url) {
        if (url == null || url.isBlank()) return null;
        String trimmed = url.strip();
        try {
            String path = new URI(trimmed).getPath();
            if (path != null) return path;
        } catch (URISyntaxException ignored) {
            // Fall through to simple query/fragment stripping.
        }
        int cut = trimmed.indexOf('?');
        int hash = trimmed.indexOf('#');
        if (hash >= 0 && (cut < 0 || hash < cut)) cut = hash;
        return cut >= 0 ? trimmed.substring(0, cut) : trimmed;
    }

    // 현재 실행 위치 및 JAR 경로 기준으로 tools/<os> 번들 후보 디렉터리 구성
    private static List<Path> defaultBundledDirs() {
        String osFolder = osSubfolderName();
        Set<Path> bases = new LinkedHashSet<>();
        addCandidateBase(bases, System.getProperty("user.dir"));
        try {
            CodeSource codeSource = BgmToolConfig.class.getProtectionDomain().getCodeSource();
            if (codeSource != null && codeSource.getLocation() != null) {
                Path codePath = Path.of(codeSource.getLocation().toURI()).toAbsolutePath().normalize();
                addCandidateBase(bases, Files.isDirectory(codePath) ? codePath : codePath.getParent());
            }
        } catch (Exception ignored) {
            // CodeSource URI may not be file-based.
        }

        Set<Path> dirs = new LinkedHashSet<>();
        for (Path base : bases) {
            dirs.add(base.resolve("tools").resolve(osFolder));
            dirs.add(base.resolve("tools"));
        }
        return List.copyOf(dirs);
    }

    private static void addCandidateBase(Set<Path> bases, String rawPath) {
        if (rawPath == null || rawPath.isBlank()) return;
        try {
            addCandidateBase(bases, Path.of(rawPath).toAbsolutePath().normalize());
        } catch (RuntimeException ignored) {
            // Ignore malformed path strings.
        }
    }

    private static void addCandidateBase(Set<Path> bases, Path base) {
        if (base == null) return;
        bases.add(base);
        Path parent = base.getParent();
        if (parent != null) {
            bases.add(parent);
        }
    }

    private static Properties loadClientProperties() {
        Properties props = new Properties();
        try (InputStream in = BgmToolConfig.class.getResourceAsStream("/client.properties")) {
            if (in != null) {
                props.load(in);
            }
        } catch (IOException ignored) {
            // Optional BGM keys may be omitted.
        }
        return props;
    }

    private static boolean isWindowsOs() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private static String osSubfolderName() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) return "windows";
        if (os.contains("mac")) return "macos";
        return "linux";
    }
}
