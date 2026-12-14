package com.crawler.engine;

import com.crawler.config.CrawlConfig;
import com.crawler.frontier.PolitenessManager;
import com.crawler.frontier.RobotsTxtManager;
import com.crawler.frontier.UrlFrontier;
import com.crawler.frontier.UrlNormalizer;
import com.crawler.index.InvertedIndex;
import com.crawler.model.CrawlTask;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Coordinates concurrent web crawling using Java 21 virtual threads,
 * per-domain politeness, robots.txt enforcement, and bounded concurrency.
 */
public class CrawlerEngine {

    private static final Logger log = LoggerFactory.getLogger(CrawlerEngine.class);
    private static final long POLL_WAIT_MS = 100L;

    private final CrawlConfig config;
    private final InvertedIndex invertedIndex;
    private final RobotsTxtManager robotsTxtManager;
    private final PolitenessManager politenessManager;
    private final PageFetcher pageFetcher;
    private final UrlFrontier frontier;

    private final AtomicInteger pagesCrawled = new AtomicInteger(0);
    private final AtomicInteger activeWorkers = new AtomicInteger(0);
    private final AtomicBoolean crawling = new AtomicBoolean(false);
    private final Semaphore concurrencyLimiter;
    private volatile ExecutorService executor;

    public CrawlerEngine(CrawlConfig config, InvertedIndex invertedIndex) {
        this.config = config;
        this.invertedIndex = invertedIndex;
        this.robotsTxtManager = new RobotsTxtManager(config.userAgent(), config.requestTimeoutMs());
        this.politenessManager = new PolitenessManager(config.politenessDelayMs());
        this.pageFetcher = new PageFetcher(config.userAgent(), config.requestTimeoutMs());
        this.concurrencyLimiter = new Semaphore(config.maxConcurrency());

        if (config.sameDomainOnly()) {
            Set<String> seedHosts = new HashSet<>();
            for (String seed : config.seedUrls()) {
                UrlNormalizer.extractHost(seed).ifPresent(seedHosts::add);
            }
            this.frontier = new UrlFrontier(seedHosts);
        } else {
            this.frontier = new UrlFrontier();
        }
    }

    /**
     * Runs the crawl synchronously until maxPages is reached or the frontier is exhausted.
     */
    public void start() {
        if (!crawling.compareAndSet(false, true)) {
            throw new IllegalStateException("Crawl is already in progress");
        }

        try {
            for (String seedUrl : config.seedUrls()) {
                frontier.addUrl(seedUrl, 0);
            }

            if (frontier.isEmpty()) {
                log.info("No valid seed URLs to crawl.");
                return;
            }

            ExecutorService vthreadExecutor = Executors.newVirtualThreadPerTaskExecutor();
            this.executor = vthreadExecutor;

            int workerCount = config.maxConcurrency();
            for (int i = 0; i < workerCount; i++) {
                vthreadExecutor.submit(this::runWorkerLoop);
            }

            shutdownAndAwait(vthreadExecutor);
            log.info("Crawl finished. Pages crawled: {}, Total indexed: {}",
                    pagesCrawled.get(), invertedIndex.getTotalDocuments());
        } finally {
            crawling.set(false);
        }
    }

    private void runWorkerLoop() {
        while (!Thread.currentThread().isInterrupted()) {
            if (pagesCrawled.get() >= config.maxPages()) {
                return;
            }

            CrawlTask task;
            activeWorkers.incrementAndGet();
            try {
                task = frontier.poll(0, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                activeWorkers.decrementAndGet();
                Thread.currentThread().interrupt();
                return;
            }

            if (task == null) {
                int remainingActive = activeWorkers.decrementAndGet();
                if (frontier.isEmpty() && remainingActive == 0) {
                    return;
                }
                try {
                    Thread.sleep(POLL_WAIT_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                continue;
            }

            try {
                processTask(task);
            } finally {
                activeWorkers.decrementAndGet();
            }
        }
    }

    private void processTask(CrawlTask task) {
        if (pagesCrawled.get() >= config.maxPages()) {
            return;
        }

        String url = task.url();
        if (!robotsTxtManager.isAllowed(url)) {
            log.debug("Blocked by robots.txt: {}", url);
            return;
        }

        Optional<String> authorityOpt = UrlNormalizer.extractAuthority(url);
        if (authorityOpt.isEmpty()) {
            return;
        }

        boolean permitAcquired = false;
        try {
            concurrencyLimiter.acquire();
            permitAcquired = true;

            if (pagesCrawled.get() >= config.maxPages()) {
                return;
            }

            politenessManager.waitForTurn(authorityOpt.get());

            Optional<PageFetcher.FetchedPage> fetchedOpt = pageFetcher.fetch(url);
            if (fetchedOpt.isEmpty()) {
                return;
            }

            if (!tryReservePageSlot()) {
                return;
            }

            PageFetcher.FetchedPage page = fetchedOpt.get();
            invertedIndex.indexDocument(page.url(), page.title(), page.content());

            if (task.depth() < config.maxDepth()) {
                int nextDepth = task.depth() + 1;
                List<String> links = page.outgoingLinks();
                for (String link : links) {
                    if (pagesCrawled.get() >= config.maxPages()) {
                        break;
                    }
                    frontier.addUrl(link, nextDepth);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            if (permitAcquired) {
                concurrencyLimiter.release();
            }
        }
    }

    private boolean tryReservePageSlot() {
        while (true) {
            int current = pagesCrawled.get();
            if (current >= config.maxPages()) {
                return false;
            }
            if (pagesCrawled.compareAndSet(current, current + 1)) {
                return true;
            }
        }
    }

    public boolean isCrawling() {
        return crawling.get();
    }

    public int getPagesCrawled() {
        return pagesCrawled.get();
    }

    public void shutdown() {
        ExecutorService exec = this.executor;
        if (exec != null) {
            exec.shutdownNow();
        }
    }

    private void shutdownAndAwait(ExecutorService vthreadExecutor) {
        vthreadExecutor.shutdown();
        try {
            if (!vthreadExecutor.awaitTermination(10, TimeUnit.MINUTES)) {
                vthreadExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            vthreadExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
