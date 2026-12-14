package com.crawler.frontier;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Normalizes URLs and filters out non-HTTP(S) schemes and binary/static asset extensions.
 */
public final class UrlNormalizer {

    private static final Set<String> ALLOWED_SCHEMES = Set.of("http", "https");

    private static final Set<String> IGNORED_EXTENSIONS = Set.of(
            ".pdf", ".jpg", ".jpeg", ".png", ".gif", ".webp", ".svg", ".ico", ".bmp", ".tiff",
            ".zip", ".tar", ".gz", ".rar", ".7z",
            ".mp4", ".mp3", ".wav", ".avi", ".mov", ".mkv", ".webm",
            ".css", ".js", ".mjs", ".map",
            ".woff", ".woff2", ".ttf", ".eot", ".otf",
            ".exe", ".dmg", ".bin", ".iso", ".doc", ".docx", ".xls", ".xlsx", ".ppt", ".pptx"
    );

    private UrlNormalizer() {
    }

    /**
     * Normalizes a raw URL string.
     *
     * @param rawUrl input URL
     * @return normalized URL if valid and crawlable, or empty otherwise
     */
    public static Optional<String> normalize(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return Optional.empty();
        }

        String trimmed = rawUrl.trim();
        // Strip fragment first so malformed fragments don't break URI parsing
        int hashIndex = trimmed.indexOf('#');
        if (hashIndex >= 0) {
            trimmed = trimmed.substring(0, hashIndex);
        }
        if (trimmed.isEmpty()) {
            return Optional.empty();
        }

        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException e) {
            return Optional.empty();
        }

        String scheme = uri.getScheme();
        if (scheme == null) {
            return Optional.empty();
        }
        scheme = scheme.toLowerCase(Locale.ROOT);
        if (!ALLOWED_SCHEMES.contains(scheme)) {
            return Optional.empty();
        }

        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            return Optional.empty();
        }
        host = host.toLowerCase(Locale.ROOT);

        int port = uri.getPort();
        if ((scheme.equals("http") && port == 80) || (scheme.equals("https") && port == 443)) {
            port = -1;
        }

        String path = uri.getRawPath();
        if (path == null || path.isEmpty()) {
            path = "/";
        } else {
            // Remove trailing slashes except for root "/"
            while (path.length() > 1 && path.endsWith("/")) {
                path = path.substring(0, path.length() - 1);
            }
        }

        if (hasIgnoredExtension(path)) {
            return Optional.empty();
        }

        String query = uri.getRawQuery();
        StringBuilder normalized = new StringBuilder();
        normalized.append(scheme).append("://").append(host);
        if (port != -1) {
            normalized.append(':').append(port);
        }
        normalized.append(path);
        if (query != null && !query.isEmpty()) {
            normalized.append('?').append(query);
        }

        return Optional.of(normalized.toString());
    }

    /**
     * Extracts the lowercase host (without port) from a URL, or empty if invalid.
     */
    public static Optional<String> extractHost(String url) {
        if (url == null || url.isBlank()) {
            return Optional.empty();
        }
        try {
            URI uri = new URI(url.trim());
            String host = uri.getHost();
            return host == null ? Optional.empty() : Optional.of(host.toLowerCase(Locale.ROOT));
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }

    /**
     * Extracts the domain key (host[:port]) for per-host politeness and robots.txt lookup.
     */
    public static Optional<String> extractAuthority(String url) {
        if (url == null || url.isBlank()) {
            return Optional.empty();
        }
        try {
            URI uri = new URI(url.trim());
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                return Optional.empty();
            }
            host = host.toLowerCase(Locale.ROOT);
            int port = uri.getPort();
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if ((scheme.equals("http") && port == 80) || (scheme.equals("https") && port == 443)) {
                port = -1;
            }
            return Optional.of(port == -1 ? host : host + ":" + port);
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }

    private static boolean hasIgnoredExtension(String path) {
        String lowerPath = path.toLowerCase(Locale.ROOT);
        for (String ext : IGNORED_EXTENSIONS) {
            if (lowerPath.endsWith(ext)) {
                return true;
            }
        }
        return false;
    }
}
