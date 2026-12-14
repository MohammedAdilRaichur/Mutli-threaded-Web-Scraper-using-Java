package com.crawler.api;

import com.crawler.config.CrawlConfig;
import com.crawler.engine.CrawlerEngine;
import com.crawler.index.InvertedIndex;
import com.crawler.index.SearchEngine;
import com.crawler.model.SearchResult;
import io.javalin.Javalin;
import io.javalin.http.HttpStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Lightweight Javalin REST API server exposing crawl, search, and index stats endpoints.
 */
public class SearchApiServer {

    private static final Logger log = LoggerFactory.getLogger(SearchApiServer.class);
    public static final int DEFAULT_PORT = 8080;

    private final InvertedIndex invertedIndex;
    private final SearchEngine searchEngine;
    private final AtomicBoolean isCrawling = new AtomicBoolean(false);
    private final AtomicReference<CrawlerEngine> activeEngine = new AtomicReference<>();
    private Javalin app;

    public SearchApiServer(InvertedIndex invertedIndex, SearchEngine searchEngine) {
        this.invertedIndex = invertedIndex;
        this.searchEngine = searchEngine;
    }

    public void start() {
        start(DEFAULT_PORT);
    }

    public void start(int port) {
        this.app = Javalin.create(config -> {
            config.showJavalinBanner = false;
        });

        app.post("/api/crawl", ctx -> {
            CrawlRequest request;
            try {
                request = ctx.bodyAsClass(CrawlRequest.class);
            } catch (Exception e) {
                ctx.status(HttpStatus.BAD_REQUEST)
                        .json(Map.of("error", "Invalid JSON payload"));
                return;
            }

            if (request == null || request.seedUrls() == null || request.seedUrls().isEmpty()) {
                ctx.status(HttpStatus.BAD_REQUEST)
                        .json(Map.of("error", "seedUrls must be a non-empty list"));
                return;
            }

            int maxDepth = request.maxDepth() != null ? request.maxDepth() : CrawlConfig.DEFAULT_MAX_DEPTH;
            int maxPages = request.maxPages() != null ? request.maxPages() : CrawlConfig.DEFAULT_MAX_PAGES;
            int maxConcurrency = request.maxConcurrency() != null
                    ? request.maxConcurrency() : CrawlConfig.DEFAULT_MAX_CONCURRENCY;
            long politenessDelayMs = request.politenessDelayMs() != null
                    ? request.politenessDelayMs() : CrawlConfig.DEFAULT_POLITENESS_DELAY_MS;
            int requestTimeoutMs = request.requestTimeoutMs() != null
                    ? request.requestTimeoutMs() : CrawlConfig.DEFAULT_REQUEST_TIMEOUT_MS;
            String userAgent = request.userAgent() != null
                    ? request.userAgent() : CrawlConfig.DEFAULT_USER_AGENT;
            boolean sameDomainOnly = request.sameDomainOnly() != null
                    ? request.sameDomainOnly() : CrawlConfig.DEFAULT_SAME_DOMAIN_ONLY;

            CrawlConfig crawlConfig;
            try {
                crawlConfig = CrawlConfig.builder()
                        .seedUrls(request.seedUrls())
                        .maxDepth(maxDepth)
                        .maxPages(maxPages)
                        .maxConcurrency(maxConcurrency)
                        .politenessDelayMs(politenessDelayMs)
                        .requestTimeoutMs(requestTimeoutMs)
                        .userAgent(userAgent)
                        .sameDomainOnly(sameDomainOnly)
                        .build();
            } catch (IllegalArgumentException e) {
                ctx.status(HttpStatus.BAD_REQUEST)
                        .json(Map.of("error", e.getMessage()));
                return;
            }

            if (!triggerCrawlAsync(crawlConfig)) {
                ctx.status(HttpStatus.CONFLICT)
                        .json(Map.of("status", "already_running", "error", "A crawl is already in progress"));
                return;
            }

            ctx.status(HttpStatus.ACCEPTED).json(Map.of(
                    "status", "started",
                    "seedUrls", crawlConfig.seedUrls(),
                    "maxDepth", crawlConfig.maxDepth(),
                    "maxPages", crawlConfig.maxPages()
            ));
        });

        app.get("/api/search", ctx -> {
            String query = ctx.queryParam("q");
            if (query == null || query.isBlank()) {
                ctx.json(List.of());
                return;
            }

            int limit = 10;
            String limitParam = ctx.queryParam("limit");
            if (limitParam != null && !limitParam.isBlank()) {
                try {
                    limit = Math.max(1, Math.min(100, Integer.parseInt(limitParam)));
                } catch (NumberFormatException e) {
                    ctx.status(HttpStatus.BAD_REQUEST)
                            .json(Map.of("error", "Invalid 'limit' parameter"));
                    return;
                }
            }

            List<SearchResult> results = searchEngine.search(query, limit);
            ctx.json(results);
        });

        app.get("/api/stats", ctx -> {
            ctx.json(Map.of(
                    "pagesIndexed", invertedIndex.getTotalDocuments(),
                    "uniqueTerms", invertedIndex.getUniqueTermCount(),
                    "isCrawling", isCrawling.get()
            ));
        });

        app.start(port);
        log.info("SearchApiServer started on port {}", app.port());
    }

    /**
     * Triggers an asynchronous crawl on a virtual thread if no crawl is currently active.
     *
     * @return true if the crawl was started, false if one is already running
     */
    public boolean triggerCrawlAsync(CrawlConfig crawlConfig) {
        if (!isCrawling.compareAndSet(false, true)) {
            return false;
        }

        CrawlerEngine engine = new CrawlerEngine(crawlConfig, invertedIndex);
        activeEngine.set(engine);

        Thread.startVirtualThread(() -> {
            try {
                engine.start();
            } catch (Exception e) {
                log.error("Crawl failed with error", e);
            } finally {
                activeEngine.compareAndSet(engine, null);
                isCrawling.set(false);
            }
        });
        return true;
    }

    public int getPort() {
        return app != null ? app.port() : -1;
    }

    public void stop() {
        CrawlerEngine engine = activeEngine.get();
        if (engine != null) {
            engine.shutdown();
        }
        if (app != null) {
            app.stop();
        }
    }

    public record CrawlRequest(
            List<String> seedUrls,
            Integer maxDepth,
            Integer maxPages,
            Integer maxConcurrency,
            Long politenessDelayMs,
            Integer requestTimeoutMs,
            String userAgent,
            Boolean sameDomainOnly
    ) {
    }
}
