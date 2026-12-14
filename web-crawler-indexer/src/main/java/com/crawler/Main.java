package com.crawler;

import com.crawler.api.SearchApiServer;
import com.crawler.config.CrawlConfig;
import com.crawler.index.InvertedIndex;
import com.crawler.index.SearchEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Application entry point starting the REST API server and optional CLI-triggered crawl.
 */
public class Main {

    private static final Logger log = LoggerFactory.getLogger(Main.class);

    public static void main(String[] args) {
        CliOptions options = parseArgs(args);

        InvertedIndex invertedIndex = new InvertedIndex();
        SearchEngine searchEngine = new SearchEngine(invertedIndex);
        SearchApiServer server = new SearchApiServer(invertedIndex, searchEngine);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log.info("Shutting down crawler and API server...");
            server.stop();
        }));

        server.start(options.port());

        if (!options.seedUrls().isEmpty()) {
            CrawlConfig config = CrawlConfig.builder()
                    .seedUrls(options.seedUrls())
                    .maxDepth(options.maxDepth())
                    .maxPages(options.maxPages())
                    .maxConcurrency(options.maxConcurrency())
                    .politenessDelayMs(options.politenessDelayMs())
                    .sameDomainOnly(options.sameDomainOnly())
                    .build();

            log.info("Starting initial CLI crawl with seeds={} maxDepth={} maxPages={}",
                    config.seedUrls(), config.maxDepth(), config.maxPages());
            server.triggerCrawlAsync(config);
        }
    }

    static CliOptions parseArgs(String[] args) {
        List<String> seeds = new ArrayList<>();
        int maxDepth = CrawlConfig.DEFAULT_MAX_DEPTH;
        int maxPages = CrawlConfig.DEFAULT_MAX_PAGES;
        int maxConcurrency = CrawlConfig.DEFAULT_MAX_CONCURRENCY;
        long politenessDelayMs = CrawlConfig.DEFAULT_POLITENESS_DELAY_MS;
        boolean sameDomainOnly = CrawlConfig.DEFAULT_SAME_DOMAIN_ONLY;
        int port = SearchApiServer.DEFAULT_PORT;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "--seed" -> {
                    if (i + 1 < args.length) {
                        String val = args[++i];
                        Arrays.stream(val.split(","))
                                .map(String::trim)
                                .filter(s -> !s.isEmpty())
                                .forEach(seeds::add);
                    }
                }
                case "--depth" -> {
                    if (i + 1 < args.length) {
                        maxDepth = Integer.parseInt(args[++i]);
                    }
                }
                case "--pages" -> {
                    if (i + 1 < args.length) {
                        maxPages = Integer.parseInt(args[++i]);
                    }
                }
                case "--concurrency" -> {
                    if (i + 1 < args.length) {
                        maxConcurrency = Integer.parseInt(args[++i]);
                    }
                }
                case "--delay" -> {
                    if (i + 1 < args.length) {
                        politenessDelayMs = Long.parseLong(args[++i]);
                    }
                }
                case "--port" -> {
                    if (i + 1 < args.length) {
                        port = Integer.parseInt(args[++i]);
                    }
                }
                case "--same-domain" -> sameDomainOnly = true;
                default -> log.warn("Ignoring unknown argument: {}", arg);
            }
        }

        return new CliOptions(seeds, maxDepth, maxPages, maxConcurrency, politenessDelayMs, sameDomainOnly, port);
    }

    record CliOptions(
            List<String> seedUrls,
            int maxDepth,
            int maxPages,
            int maxConcurrency,
            long politenessDelayMs,
            boolean sameDomainOnly,
            int port
    ) {
    }
}
