package com.crawler.frontier;

import com.crawler.model.CrawlTask;

import java.util.Optional;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Thread-safe URL frontier with pre-enqueue normalization and deduplication.
 */
public class UrlFrontier {

    private final BlockingQueue<CrawlTask> queue = new LinkedBlockingQueue<>();
    private final Set<String> visitedUrls = ConcurrentHashMap.newKeySet();
    private final Set<String> allowedDomains;

    public UrlFrontier() {
        this.allowedDomains = Set.of();
    }

    public UrlFrontier(Set<String> allowedDomains) {
        this.allowedDomains = allowedDomains == null ? Set.of() : Set.copyOf(allowedDomains);
    }

    /**
     * Normalizes, deduplicates, and enqueues a URL if it has not been seen before.
     *
     * @return true if the URL was added to the queue
     */
    public boolean addUrl(String rawUrl, int depth) {
        Optional<String> normalizedOpt = UrlNormalizer.normalize(rawUrl);
        if (normalizedOpt.isEmpty()) {
            return false;
        }

        String normalized = normalizedOpt.get();
        if (!allowedDomains.isEmpty()) {
            Optional<String> host = UrlNormalizer.extractHost(normalized);
            if (host.isEmpty() || !allowedDomains.contains(host.get())) {
                return false;
            }
        }

        if (visitedUrls.add(normalized)) {
            return queue.offer(new CrawlTask(normalized, depth));
        }
        return false;
    }

    public CrawlTask poll(long timeout, TimeUnit unit) throws InterruptedException {
        return queue.poll(timeout, unit);
    }

    public boolean isEmpty() {
        return queue.isEmpty();
    }

    public int queueSize() {
        return queue.size();
    }

    public int visitedCount() {
        return visitedUrls.size();
    }
}
