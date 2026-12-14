package com.crawler.model;

/**
 * Represents a ranked search result returned by the search engine.
 */
public record SearchResult(
        String url,
        String title,
        double score,
        String snippet
) {
}
