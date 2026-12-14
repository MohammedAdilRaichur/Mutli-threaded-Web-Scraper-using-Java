package com.crawler.model;

/**
 * Represents a pending URL to be crawled along with its depth from a seed URL.
 */
public record CrawlTask(String url, int depth) {
}
