package com.crawler.index;

import com.crawler.model.PageDocument;
import com.crawler.model.SearchResult;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Executes TF-IDF ranked search queries against an {@link InvertedIndex}.
 */
public class SearchEngine {

    private static final int SNIPPET_MAX_LENGTH = 160;
    private static final int SNIPPET_LEAD_CHARS = 50;

    private final InvertedIndex invertedIndex;

    public SearchEngine(InvertedIndex invertedIndex) {
        this.invertedIndex = invertedIndex;
    }

    /**
     * Searches indexed documents using TF-IDF scoring and returns up to {@code limit} results.
     */
    public List<SearchResult> search(String query, int limit) {
        if (query == null || query.isBlank() || limit <= 0) {
            return List.of();
        }

        int totalDocs = invertedIndex.getTotalDocuments();
        if (totalDocs == 0) {
            return List.of();
        }

        List<String> rawTokens = TextTokenizer.tokenize(query);
        if (rawTokens.isEmpty()) {
            return List.of();
        }

        Set<String> queryTerms = new LinkedHashSet<>(rawTokens);
        Map<Integer, Double> scores = new ConcurrentHashMap<>();

        for (String term : queryTerms) {
            Map<Integer, Integer> postings = invertedIndex.getPostings(term);
            if (postings.isEmpty()) {
                continue;
            }

            int docFreq = postings.size();
            double idf = Math.log((totalDocs + 1.0) / (docFreq + 1.0)) + 1.0;

            for (Map.Entry<Integer, Integer> entry : postings.entrySet()) {
                int docId = entry.getKey();
                int tf = entry.getValue();
                PageDocument doc = invertedIndex.getDocument(docId);
                if (doc == null || doc.wordCount() <= 0) {
                    continue;
                }

                double normalizedTf = tf / (double) doc.wordCount();
                double termScore = normalizedTf * idf;
                scores.merge(docId, termScore, Double::sum);
            }
        }

        if (scores.isEmpty()) {
            return List.of();
        }

        List<Map.Entry<Integer, Double>> ranked = new ArrayList<>(scores.entrySet());
        ranked.sort(Comparator
                .<Map.Entry<Integer, Double>>comparingDouble(Map.Entry::getValue)
                .reversed()
                .thenComparingInt(Map.Entry::getKey));

        int resultCount = Math.min(limit, ranked.size());
        List<SearchResult> results = new ArrayList<>(resultCount);
        for (int i = 0; i < resultCount; i++) {
            Map.Entry<Integer, Double> entry = ranked.get(i);
            PageDocument doc = invertedIndex.getDocument(entry.getKey());
            if (doc != null) {
                String snippet = generateSnippet(doc.content(), queryTerms);
                results.add(new SearchResult(doc.url(), doc.title(), entry.getValue(), snippet));
            }
        }
        return results;
    }

    private String generateSnippet(String content, Set<String> queryTerms) {
        if (content == null || content.isBlank()) {
            return "";
        }

        String lowerContent = content.toLowerCase(Locale.ROOT);
        int matchIdx = -1;

        for (String term : queryTerms) {
            int idx = lowerContent.indexOf(term);
            if (idx >= 0 && (matchIdx < 0 || idx < matchIdx)) {
                matchIdx = idx;
            }
        }

        if (content.length() <= SNIPPET_MAX_LENGTH) {
            return content;
        }

        int start = 0;
        if (matchIdx >= 0) {
            start = Math.max(0, matchIdx - SNIPPET_LEAD_CHARS);
        }
        int end = Math.min(content.length(), start + SNIPPET_MAX_LENGTH);
        if (end == content.length()) {
            start = Math.max(0, end - SNIPPET_MAX_LENGTH);
        }

        String snippet = content.substring(start, end).trim();
        if (start > 0) {
            snippet = "..." + snippet;
        }
        if (end < content.length()) {
            snippet = snippet + "...";
        }
        return snippet;
    }
}
