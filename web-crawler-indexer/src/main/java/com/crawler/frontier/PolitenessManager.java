package com.crawler.frontier;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Enforces per-domain politeness delays without blocking parallel requests across different domains.
 */
public class PolitenessManager {

    private final ConcurrentHashMap<String, Long> domainNextAllowedTime = new ConcurrentHashMap<>();
    private final long politenessDelayMs;

    public PolitenessManager(long politenessDelayMs) {
        if (politenessDelayMs < 0) {
            throw new IllegalArgumentException("politenessDelayMs must be >= 0");
        }
        this.politenessDelayMs = politenessDelayMs;
    }

    /**
     * Atomically reserves the next crawl slot for the given domain and sleeps if necessary.
     */
    public void waitForTurn(String domain) {
        if (domain == null || domain.isBlank() || politenessDelayMs == 0) {
            return;
        }

        long now = System.currentTimeMillis();
        long[] scheduledAt = new long[1];

        domainNextAllowedTime.compute(domain, (key, nextAllowed) -> {
            long slot = (nextAllowed == null || nextAllowed <= now) ? now : nextAllowed;
            scheduledAt[0] = slot;
            return slot + politenessDelayMs;
        });

        long sleepMs = scheduledAt[0] - System.currentTimeMillis();
        if (sleepMs > 0) {
            try {
                Thread.sleep(sleepMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
