package com.crawler.config;

import java.util.List;
import java.util.Objects;

/**
 * Immutable configuration for a crawl session.
 */
public record CrawlConfig(
        List<String> seedUrls,
        int maxDepth,
        int maxPages,
        int maxConcurrency,
        long politenessDelayMs,
        int requestTimeoutMs,
        String userAgent,
        boolean sameDomainOnly
) {
    public static final int DEFAULT_MAX_DEPTH = 2;
    public static final int DEFAULT_MAX_PAGES = 100;
    public static final int DEFAULT_MAX_CONCURRENCY = 10;
    public static final long DEFAULT_POLITENESS_DELAY_MS = 500L;
    public static final int DEFAULT_REQUEST_TIMEOUT_MS = 5000;
    public static final String DEFAULT_USER_AGENT = "JavaSearchCrawler/1.0";
    public static final boolean DEFAULT_SAME_DOMAIN_ONLY = false;

    public CrawlConfig {
        seedUrls = seedUrls == null ? List.of() : List.copyOf(seedUrls);
        if (maxDepth < 0) {
            throw new IllegalArgumentException("maxDepth must be >= 0");
        }
        if (maxPages <= 0) {
            throw new IllegalArgumentException("maxPages must be > 0");
        }
        if (maxConcurrency <= 0) {
            throw new IllegalArgumentException("maxConcurrency must be > 0");
        }
        if (politenessDelayMs < 0) {
            throw new IllegalArgumentException("politenessDelayMs must be >= 0");
        }
        if (requestTimeoutMs <= 0) {
            throw new IllegalArgumentException("requestTimeoutMs must be > 0");
        }
        userAgent = (userAgent == null || userAgent.isBlank()) ? DEFAULT_USER_AGENT : userAgent;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private List<String> seedUrls = List.of();
        private int maxDepth = DEFAULT_MAX_DEPTH;
        private int maxPages = DEFAULT_MAX_PAGES;
        private int maxConcurrency = DEFAULT_MAX_CONCURRENCY;
        private long politenessDelayMs = DEFAULT_POLITENESS_DELAY_MS;
        private int requestTimeoutMs = DEFAULT_REQUEST_TIMEOUT_MS;
        private String userAgent = DEFAULT_USER_AGENT;
        private boolean sameDomainOnly = DEFAULT_SAME_DOMAIN_ONLY;

        private Builder() {
        }

        public Builder seedUrls(List<String> seedUrls) {
            this.seedUrls = Objects.requireNonNull(seedUrls, "seedUrls must not be null");
            return this;
        }

        public Builder maxDepth(int maxDepth) {
            this.maxDepth = maxDepth;
            return this;
        }

        public Builder maxPages(int maxPages) {
            this.maxPages = maxPages;
            return this;
        }

        public Builder maxConcurrency(int maxConcurrency) {
            this.maxConcurrency = maxConcurrency;
            return this;
        }

        public Builder politenessDelayMs(long politenessDelayMs) {
            this.politenessDelayMs = politenessDelayMs;
            return this;
        }

        public Builder requestTimeoutMs(int requestTimeoutMs) {
            this.requestTimeoutMs = requestTimeoutMs;
            return this;
        }

        public Builder userAgent(String userAgent) {
            this.userAgent = userAgent;
            return this;
        }

        public Builder sameDomainOnly(boolean sameDomainOnly) {
            this.sameDomainOnly = sameDomainOnly;
            return this;
        }

        public CrawlConfig build() {
            return new CrawlConfig(
                    seedUrls,
                    maxDepth,
                    maxPages,
                    maxConcurrency,
                    politenessDelayMs,
                    requestTimeoutMs,
                    userAgent,
                    sameDomainOnly
            );
        }
    }
}
