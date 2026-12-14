package com.crawler.index;

import com.crawler.model.PageDocument;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread-safe in-memory inverted index storing documents and term-frequency postings.
 */
public class InvertedIndex {

    public static final int MAX_CONTENT_LENGTH = 100_000;
    private static final int TITLE_TERM_WEIGHT = 2;

    private final ConcurrentHashMap<Integer, PageDocument> documents = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ConcurrentHashMap<Integer, Integer>> index = new ConcurrentHashMap<>();
    private final AtomicInteger docIdGenerator = new AtomicInteger(0);

    /**
     * Indexes a crawled page document thread-safely, weighting title terms 2x.
     */
    public void indexDocument(String url, String title, String content) {
        String safeUrl = url == null ? "" : url;
        String safeTitle = title == null ? "" : title;
        String safeContent = content == null ? "" : content;
        if (safeContent.length() > MAX_CONTENT_LENGTH) {
            safeContent = safeContent.substring(0, MAX_CONTENT_LENGTH);
        }

        List<String> titleTokens = TextTokenizer.tokenize(safeTitle);
        List<String> contentTokens = TextTokenizer.tokenize(safeContent);
        int wordCount = titleTokens.size() + contentTokens.size();

        int docId = docIdGenerator.incrementAndGet();
        PageDocument document = new PageDocument(docId, safeUrl, safeTitle, safeContent, wordCount);
        documents.put(docId, document);

        for (String token : titleTokens) {
            index.computeIfAbsent(token, k -> new ConcurrentHashMap<>())
                    .merge(docId, TITLE_TERM_WEIGHT, Integer::sum);
        }
        for (String token : contentTokens) {
            index.computeIfAbsent(token, k -> new ConcurrentHashMap<>())
                    .merge(docId, 1, Integer::sum);
        }
    }

    public PageDocument getDocument(int docId) {
        return documents.get(docId);
    }

    public int getTotalDocuments() {
        return documents.size();
    }

    public int getUniqueTermCount() {
        return index.size();
    }

    public Map<Integer, Integer> getPostings(String term) {
        if (term == null || term.isBlank()) {
            return Collections.emptyMap();
        }
        ConcurrentHashMap<Integer, Integer> postings = index.get(term);
        return postings == null ? Collections.emptyMap() : Collections.unmodifiableMap(postings);
    }
}
