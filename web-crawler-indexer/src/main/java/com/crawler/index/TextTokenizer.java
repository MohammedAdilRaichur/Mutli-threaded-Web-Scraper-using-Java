package com.crawler.index;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Tokenizes text into normalized, stop-word-filtered terms for indexing and querying.
 */
public final class TextTokenizer {

    private static final Set<String> STOP_WORDS = Set.of(
            "the", "is", "at", "which", "on", "and", "a", "to", "in", "of", "for", "it",
            "as", "be", "by", "this", "that", "with", "from", "or", "an", "are", "was",
            "were", "been", "has", "have", "had", "but", "not", "so", "if", "they", "we",
            "you", "he", "she", "can", "will", "all", "about", "more", "into", "no", "do",
            "does", "did", "their", "them", "these", "those", "there", "here", "when",
            "where", "who", "what", "how", "why", "its", "our", "your", "his", "her",
            "up", "out", "over", "than", "then", "also", "just", "only", "such", "may"
    );

    private TextTokenizer() {
    }

    /**
     * Lowercases input, strips non-alphanumeric punctuation, splits on whitespace,
     * and filters stop words and tokens shorter than 2 characters.
     */
    public static List<String> tokenize(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }

        String cleaned = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\s]", " ");
        String[] parts = cleaned.trim().split("\\s+");
        List<String> tokens = new ArrayList<>(parts.length);

        for (String part : parts) {
            if (part.length() >= 2 && !STOP_WORDS.contains(part)) {
                tokens.add(part);
            }
        }
        return tokens;
    }
}
