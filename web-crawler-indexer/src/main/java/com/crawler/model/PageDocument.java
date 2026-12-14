package com.crawler.model;

/**
 * Represents an indexed web page stored in the document repository.
 */
public record PageDocument(
        int docId,
        String url,
        String title,
        String content,
        int wordCount
) {
}
