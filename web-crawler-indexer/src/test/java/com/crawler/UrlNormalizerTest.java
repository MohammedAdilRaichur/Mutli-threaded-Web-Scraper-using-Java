package com.crawler;

import com.crawler.frontier.UrlFrontier;
import com.crawler.frontier.UrlNormalizer;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UrlNormalizerTest {

    @Test
    void stripsFragmentsAndNormalizesSchemeAndHost() {
        Optional<String> normalized = UrlNormalizer.normalize("HTTPS://Example.COM/Docs/Guide#section-2");
        assertTrue(normalized.isPresent());
        assertEquals("https://example.com/Docs/Guide", normalized.get());
    }

    @Test
    void removesTrailingSlashExceptRoot() {
        assertEquals(Optional.of("http://example.com/"), UrlNormalizer.normalize("http://EXAMPLE.com/"));
        assertEquals(Optional.of("http://example.com/"), UrlNormalizer.normalize("http://EXAMPLE.com"));
        assertEquals(Optional.of("http://example.com/about"), UrlNormalizer.normalize("http://example.com/about/"));
        assertEquals(Optional.of("http://example.com/search?q=java"),
                UrlNormalizer.normalize("http://example.com/search/?q=java#top"));
    }

    @Test
    void rejectsNonHttpSchemesAndBinaryExtensions() {
        assertTrue(UrlNormalizer.normalize("mailto:admin@example.com").isEmpty());
        assertTrue(UrlNormalizer.normalize("javascript:void(0)").isEmpty());
        assertTrue(UrlNormalizer.normalize("tel:+15551234567").isEmpty());
        assertTrue(UrlNormalizer.normalize("ftp://example.com/file.txt").isEmpty());

        assertTrue(UrlNormalizer.normalize("https://example.com/images/logo.png").isEmpty());
        assertTrue(UrlNormalizer.normalize("https://example.com/images/photo.JPG?size=large").isEmpty());
        assertTrue(UrlNormalizer.normalize("https://example.com/manual.pdf").isEmpty());
        assertTrue(UrlNormalizer.normalize("https://example.com/archive.zip").isEmpty());
        assertTrue(UrlNormalizer.normalize("https://example.com/video.mp4").isEmpty());
        assertTrue(UrlNormalizer.normalize("https://example.com/styles/app.css").isEmpty());
        assertTrue(UrlNormalizer.normalize("https://example.com/scripts/main.js").isEmpty());
    }

    @Test
    void frontierDeduplicatesEquivalentNormalizedUrls() {
        UrlFrontier frontier = new UrlFrontier();

        assertTrue(frontier.addUrl("HTTP://Example.COM/articles/", 0));
        assertFalse(frontier.addUrl("http://example.com/articles#comments", 1));
        assertFalse(frontier.addUrl("http://example.com:80/articles", 1));
        assertFalse(frontier.addUrl("mailto:info@example.com", 1));
        assertFalse(frontier.addUrl("http://example.com/banner.png", 1));

        assertEquals(1, frontier.queueSize());
        assertEquals(1, frontier.visitedCount());
    }
}
