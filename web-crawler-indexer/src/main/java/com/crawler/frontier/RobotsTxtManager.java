package com.crawler.frontier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fetches, parses, and caches robots.txt Disallow rules per origin.
 */
public class RobotsTxtManager {

    private static final Logger log = LoggerFactory.getLogger(RobotsTxtManager.class);

    private final ConcurrentHashMap<String, List<String>> disallowedRulesCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Object> originLocks = new ConcurrentHashMap<>();
    private final HttpClient httpClient;
    private final String userAgent;
    private final int requestTimeoutMs;

    public RobotsTxtManager(String userAgent, int requestTimeoutMs) {
        this.userAgent = userAgent;
        this.requestTimeoutMs = requestTimeoutMs;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(requestTimeoutMs))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /**
     * Checks whether the given URL is permitted by the target host's robots.txt.
     * Defaults to {@code true} if robots.txt is missing, unreachable, or times out.
     */
    public boolean isAllowed(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            return false;
        }

        String scheme = uri.getScheme();
        String authority = uri.getAuthority();
        if (scheme == null || authority == null) {
            return false;
        }

        String origin = scheme.toLowerCase(Locale.ROOT) + "://" + authority.toLowerCase(Locale.ROOT);
        List<String> disallowedPaths = getDisallowedPaths(origin);

        String path = uri.getRawPath();
        if (path == null || path.isEmpty()) {
            path = "/";
        }
        if (uri.getRawQuery() != null) {
            path = path + "?" + uri.getRawQuery();
        }

        for (String disallowed : disallowedPaths) {
            if (disallowed.equals("/") || path.startsWith(disallowed)) {
                return false;
            }
        }
        return true;
    }

    private List<String> getDisallowedPaths(String origin) {
        List<String> cached = disallowedRulesCache.get(origin);
        if (cached != null) {
            return cached;
        }

        // Per-origin lock prevents duplicate fetches without blocking unrelated origins or CHM bins.
        Object lock = originLocks.computeIfAbsent(origin, k -> new Object());
        synchronized (lock) {
            cached = disallowedRulesCache.get(origin);
            if (cached != null) {
                return cached;
            }
            List<String> rules = fetchAndParse(origin);
            disallowedRulesCache.put(origin, rules);
            return rules;
        }
    }

    private List<String> fetchAndParse(String origin) {
        String robotsUrl = origin + "/robots.txt";
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(robotsUrl))
                    .timeout(Duration.ofMillis(requestTimeoutMs))
                    .header("User-Agent", userAgent)
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return parseRobotsTxt(response.body(), userAgent);
            }
            return List.of();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return List.of();
        } catch (Exception e) {
            log.debug("Could not fetch robots.txt from {} (defaulting to allowed): {}", robotsUrl, e.getMessage());
            return List.of();
        }
    }

    /**
     * Parses Disallow directives for the matching user-agent or wildcard (*).
     */
    static List<String> parseRobotsTxt(String content, String crawlerUserAgent) {
        if (content == null || content.isBlank()) {
            return List.of();
        }

        List<String> wildcardDisallows = new ArrayList<>();
        List<String> specificDisallows = new ArrayList<>();
        String normalizedAgent = crawlerUserAgent == null ? "" : crawlerUserAgent.toLowerCase(Locale.ROOT);

        boolean inWildcardGroup = false;
        boolean inSpecificGroup = false;
        boolean seenRuleInGroup = false;

        String[] lines = content.split("\\R");
        for (String rawLine : lines) {
            int commentIdx = rawLine.indexOf('#');
            String line = (commentIdx >= 0 ? rawLine.substring(0, commentIdx) : rawLine).trim();
            if (line.isEmpty()) {
                continue;
            }

            int colonIdx = line.indexOf(':');
            if (colonIdx <= 0) {
                continue;
            }

            String directive = line.substring(0, colonIdx).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colonIdx + 1).trim();

            if (directive.equals("user-agent")) {
                if (seenRuleInGroup) {
                    inWildcardGroup = false;
                    inSpecificGroup = false;
                    seenRuleInGroup = false;
                }
                String targetAgent = value.toLowerCase(Locale.ROOT);
                if (targetAgent.equals("*")) {
                    inWildcardGroup = true;
                } else if (!normalizedAgent.isEmpty()
                        && (normalizedAgent.equals(targetAgent) || normalizedAgent.startsWith(targetAgent))) {
                    inSpecificGroup = true;
                }
            } else if (directive.equals("disallow")) {
                seenRuleInGroup = true;
                if (!value.isEmpty()) {
                    if (inSpecificGroup) {
                        specificDisallows.add(value);
                    } else if (inWildcardGroup) {
                        wildcardDisallows.add(value);
                    }
                }
            } else {
                seenRuleInGroup = true;
            }
        }

        List<String> activeRules = !specificDisallows.isEmpty() ? specificDisallows : wildcardDisallows;
        return List.copyOf(activeRules);
    }
}
