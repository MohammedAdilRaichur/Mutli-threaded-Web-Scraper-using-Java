package com.crawler;

import com.crawler.index.InvertedIndex;
import com.crawler.index.SearchEngine;
import com.crawler.index.TextTokenizer;
import com.crawler.model.SearchResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InvertedIndexTest {

    @Test
    void tokenizerRemovesStopWordsAndShortTokens() {
        List<String> tokens = TextTokenizer.tokenize("The quick brown fox is on a mat, in the sun!");
        assertEquals(List.of("quick", "brown", "fox", "mat", "sun"), tokens);
        assertTrue(TextTokenizer.tokenize("the is at which on and a to in").isEmpty());
    }

    @Test
    void ranksMostRelevantDocumentFirstForSingleAndMultiWordQueries() {
        InvertedIndex index = new InvertedIndex();
        index.indexDocument(
                "https://example.com/java-threads",
                "Java Virtual Threads Guide",
                "Java virtual threads enable high throughput concurrent web servers and crawlers in Java."
        );
        index.indexDocument(
                "https://example.com/search-engine",
                "Building Search Engines",
                "An inverted index maps terms to documents and computes TF-IDF relevance scores for search queries."
        );
        index.indexDocument(
                "https://example.com/java-search",
                "Java Search Engine",
                "Implementing a search engine in Java with an inverted index, TF-IDF ranking, and virtual threads."
        );
        index.indexDocument(
                "https://example.com/cooking",
                "Pasta Recipe",
                "Boil water, cook pasta until al dente, and serve with fresh tomato basil sauce."
        );

        SearchEngine searchEngine = new SearchEngine(index);

        // Single-word rare term query -> pasta doc should rank first
        List<SearchResult> pastaResults = searchEngine.search("pasta", 10);
        assertEquals(1, pastaResults.size());
        assertEquals("https://example.com/cooking", pastaResults.get(0).url());

        // Single-word query with higher term density + title boost in java-threads
        List<SearchResult> virtualResults = searchEngine.search("virtual", 10);
        assertEquals(2, virtualResults.size());
        assertEquals("https://example.com/java-threads", virtualResults.get(0).url());

        // Multi-word query combining java + search + inverted + index -> java-search should win
        List<SearchResult> multiResults = searchEngine.search("java inverted index search", 10);
        assertFalse(multiResults.isEmpty());
        assertEquals("https://example.com/java-search", multiResults.get(0).url());
        assertTrue(multiResults.get(0).score() > multiResults.get(1).score());
    }

    @Test
    void ignoresStopWordsInQuery() {
        InvertedIndex index = new InvertedIndex();
        index.indexDocument(
                "https://example.com/a",
                "Sample Page",
                "The crawler visits web pages and indexes text."
        );

        SearchEngine searchEngine = new SearchEngine(index);
        assertTrue(searchEngine.search("the and in on is", 10).isEmpty());

        List<SearchResult> results = searchEngine.search("the crawler in", 10);
        assertEquals(1, results.size());
        assertEquals("https://example.com/a", results.get(0).url());
    }

    @Test
    void truncatesHugeContentAndGeneratesContextualSnippet() {
        InvertedIndex index = new InvertedIndex();
        String prefix = "lorem ipsum dolor sit amet ".repeat(15);
        String target = "uniqueconcurrencytoken appears right here in the document ";
        String suffix = "consectetur adipiscing elit ".repeat(5000);
        String hugeBody = prefix + target + suffix;
        assertTrue(hugeBody.length() > InvertedIndex.MAX_CONTENT_LENGTH);

        index.indexDocument("https://example.com/large", "Large Document", hugeBody);
        assertEquals(InvertedIndex.MAX_CONTENT_LENGTH, index.getDocument(1).content().length());

        SearchEngine searchEngine = new SearchEngine(index);
        List<SearchResult> results = searchEngine.search("uniqueconcurrencytoken", 10);
        assertEquals(1, results.size());
        String snippet = results.get(0).snippet();
        assertTrue(snippet.contains("uniqueconcurrencytoken"));
        assertTrue(snippet.length() <= 170);
    }
}
