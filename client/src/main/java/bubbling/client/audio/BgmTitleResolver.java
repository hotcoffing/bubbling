package bubbling.client.audio;

import bubbling.common.codec.JsonCodec;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

// 외부 음악 URL에서 즉시 표시할 임시 라벨을 만들고 실제 곡 제목을 비동기 조회
public final class BgmTitleResolver {
    private static final int MAX_LABEL_LENGTH = 36;
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private static final JsonCodec CODEC = new JsonCodec();

    private record OEmbedResponse(String title) {}

    private BgmTitleResolver() {
    }

    // 제목 조회 전 화면에 먼저 띄울 임시 제목 생성 (유튜브 ID / 파일명 / 도메인 추출)
    public static String fallbackLabel(String url) {
        if (url == null || url.isBlank()) {
            return "재생 중인 음악 없음";
        }
        String trimmed = url.strip();
        try {
            URI uri = URI.create(trimmed);
            String host = uri.getHost();
            if (isYouTubeHost(host)) {
                String videoId = extractYouTubeId(uri, host);
                return videoId != null && !videoId.isBlank()
                        ? "YouTube (" + videoId + ")"
                        : "YouTube 링크";
            }
            if (BgmToolConfig.isDirectAudioUrl(trimmed) && uri.getPath() != null) {
                String path = uri.getPath();
                int slash = path.lastIndexOf('/');
                String rawName = slash >= 0 ? path.substring(slash + 1) : path;
                String decoded = java.net.URLDecoder.decode(rawName, StandardCharsets.UTF_8);
                int dot = decoded.lastIndexOf('.');
                String stem = dot > 0 ? decoded.substring(0, dot) : decoded;
                if (!stem.isBlank()) {
                    return truncate(stem);
                }
            }
            if (host != null && !host.isBlank()) {
                String cleanHost = host.startsWith("www.") ? host.substring(4) : host;
                String path = uri.getPath();
                if (path != null && !path.isBlank() && !"/".equals(path)) {
                    String compact = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
                    return truncate(cleanHost + compact);
                }
                return truncate(cleanHost);
            }
        } catch (RuntimeException ignored) {
            // Fall back to truncated raw URL string below.
        }
        return truncate(trimmed);
    }

    public static boolean isYouTubeUrl(String url) {
        if (url == null || url.isBlank()) return false;
        try {
            return isYouTubeHost(URI.create(url.strip()).getHost());
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    public static Optional<String> parseOEmbedTitle(String json) {
        if (json == null || json.isBlank()) return Optional.empty();
        try {
            OEmbedResponse response = CODEC.fromPayload(json, OEmbedResponse.class);
            if (response != null && response.title() != null && !response.title().isBlank()) {
                return Optional.of(response.title().strip());
            }
        } catch (RuntimeException ignored) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    // 유튜브 oEmbed API 우선 조회 후, 일반 외부 링크는 yt-dlp --print title로 제목 추출
    public static Optional<String> resolveTitle(String url, BgmToolConfig toolConfig) {
        if (url == null || url.isBlank()) return Optional.empty();
        String trimmed = url.strip();
        if (isYouTubeUrl(trimmed)) {
            Optional<String> oEmbed = fetchYouTubeOEmbedTitle(trimmed);
            if (oEmbed.isPresent()) {
                return oEmbed;
            }
        }
        if (toolConfig != null && !BgmToolConfig.isDirectAudioUrl(trimmed)) {
            Optional<Path> ytDlp = toolConfig.resolveYtDlp();
            if (ytDlp.isPresent()) {
                return fetchYtDlpTitle(ytDlp.get(), trimmed);
            }
        }
        return Optional.empty();
    }

    private static Optional<String> fetchYouTubeOEmbedTitle(String url) {
        try {
            String endpoint = "https://www.youtube.com/oembed?url="
                    + URLEncoder.encode(url, StandardCharsets.UTF_8)
                    + "&format=json";
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return parseOEmbedTitle(response.body());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException ignored) {
            // Fall through gracefully.
        }
        return Optional.empty();
    }

    private static Optional<String> fetchYtDlpTitle(Path ytDlp, String url) {
        Process process = null;
        try {
            process = new ProcessBuilder(
                    ytDlp.toString(),
                    "--no-playlist",
                    "--no-warnings",
                    "--print", "title",
                    url)
                    .redirectErrorStream(false)
                    .start();
            try (InputStream out = process.getInputStream()) {
                byte[] bytes = out.readNBytes(2048);
                boolean exited = process.waitFor(5, TimeUnit.SECONDS);
                if (exited && process.exitValue() == 0) {
                    String raw = new String(bytes, StandardCharsets.UTF_8).strip();
                    int newline = raw.indexOf('\n');
                    String firstLine = (newline >= 0 ? raw.substring(0, newline) : raw).strip();
                    if (!firstLine.isBlank()) {
                        return Optional.of(firstLine);
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException ignored) {
            return Optional.empty();
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
        return Optional.empty();
    }

    private static boolean isYouTubeHost(String host) {
        if (host == null) return false;
        String lower = host.toLowerCase(Locale.ROOT);
        return lower.equals("youtu.be")
                || lower.equals("www.youtu.be")
                || lower.equals("youtube.com")
                || lower.endsWith(".youtube.com");
    }

    private static String extractYouTubeId(URI uri, String host) {
        String lowerHost = host.toLowerCase(Locale.ROOT);
        String path = uri.getPath() == null ? "" : uri.getPath();
        if (lowerHost.contains("youtu.be")) {
            return firstSegment(path);
        }
        String query = uri.getRawQuery();
        if (query != null) {
            for (String pair : query.split("&")) {
                int eq = pair.indexOf('=');
                String key = eq >= 0 ? pair.substring(0, eq) : pair;
                if ("v".equals(key) && eq >= 0 && eq + 1 < pair.length()) {
                    return pair.substring(eq + 1);
                }
            }
        }
        for (String prefix : new String[] {"/shorts/", "/live/", "/embed/"}) {
            if (path.startsWith(prefix)) {
                return firstSegment(path.substring(prefix.length()));
            }
        }
        return null;
    }

    private static String firstSegment(String path) {
        String trimmed = path.startsWith("/") ? path.substring(1) : path;
        int slash = trimmed.indexOf('/');
        String segment = slash >= 0 ? trimmed.substring(0, slash) : trimmed;
        return segment.isBlank() ? null : segment;
    }

    private static String truncate(String text) {
        if (text.length() <= MAX_LABEL_LENGTH) return text;
        return text.substring(0, MAX_LABEL_LENGTH - 1) + "…";
    }
}
