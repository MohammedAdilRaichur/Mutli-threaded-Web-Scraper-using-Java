package com.crawler;

import com.crawler.api.SearchApiServer;
import com.crawler.config.CrawlConfig;
import com.crawler.engine.CrawlerEngine;
import com.crawler.index.InvertedIndex;
import com.crawler.index.SearchEngine;
import com.crawler.model.SearchResult;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrawlerIntegrationTest {

    private HttpServer mockServer;
    private String baseUrl;

    @BeforeEach
    void setUp() throws IOException {
        mockServer = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        mockServer.setExecutor(Executors.newVirtualThreadPerTaskExecutor());

        mockServer.createContext("/robots.txt", exchange -> sendResponse(
                exchange, 200, "text/plain",
                """
                User-agent: *
                Disallow: /private
                """
        ));

        mockServer.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            if (!"/".equals(path)) {
                sendResponse(exchange, 404, "text/plain", "Not Found");
                return;
            }
            sendResponse(exchange, 200, "text/html",
                    """
                    <html>
                      <head><title>Home Hub</title></head>
                      <body>
                        <p>Welcome to the root portal covering distributed systems and search.</p>
                        <a href="/pageA">Page A</a>
                        <a href="/private/secret">Secret Page</a>
                        <a href="mailto:contact@localhost">Email</a>
                        <a href="/logo.png">Logo</a>
                      </body>
                    </html>
                    """
            );
        });

        mockServer.createContext("/pageA", exchange -> sendResponse(
                exchange, 200, "text/html",
                """
                <html>
                  <head><title>Page A - Concurrency</title></head>
                  <body>
                    <p>Java virtual threads simplify concurrent network crawling.</p>
                    <a href="/pageB">Page B</a>
                    <a href="/">Back Home</a>
                  </body>
                </html>
                """
        ));

        mockServer.createContext("/pageB", exchange -> sendResponse(
                exchange, 200, "text/html",
                """
                <html>
                  <head><title>Page B - Indexing</title></head>
                  <body>
                    <p>Inverted index data structures power fast full-text search.</p>
                    <a href="/pageA">Back to A</a>
                    <a href="/pageC">Page C</a>
                  </body>
                </html>
                """
        ));

        mockServer.createContext("/pageC", exchange -> sendResponse(
                exchange, 200, "text/html",
                """
                <html>
                  <head><title>Page C - Algorithms</title></head>
                  <body>
                    <p>TF-IDF scoring ranks search results by term frequency and inverse document frequency.</p>
                    <a href="/pageB#top">Page B Fragment</a>
                  </body>
                </html>
                """
        ));

        mockServer.createContext("/private/secret", exchange -> sendResponse(
                exchange, 200, "text/html",
                """
                <html>
                  <head><title>Secret Vault</title></head>
                  <body>
                    <p>Classified secret token xyzzy should never be crawled or indexed.</p>
                  </body>
                </html>
                """
        ));

        mockServer.start();
        baseUrl = "http://localhost:" + mockServer.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        if (mockServer != null) {
            mockServer.stop(0);
        }
    }

    @Test
    void crawlsAllowedPagesRespectsRobotsAndHandlesCycles() {
        CrawlConfig config = CrawlConfig.builder()
                .seedUrls(List.of(baseUrl + "/"))
                .maxDepth(4)
                .maxPages(20)
                .maxConcurrency(4)
                .politenessDelayMs(25)
                .requestTimeoutMs(3000)
                .build();

        InvertedIndex index = new InvertedIndex();
        CrawlerEngine engine = new CrawlerEngine(config, index);
        engine.start();

        assertEquals(4, index.getTotalDocuments(), "Expected exactly 4 allowed pages to be indexed");
        assertEquals(4, engine.getPagesCrawled());

        SearchEngine searchEngine = new SearchEngine(index);

        // /private/secret must not be indexed
        assertTrue(searchEngine.search("classified xyzzy", 10).isEmpty());

        // Verify expected ranking for specific page content
        List<SearchResult> tfidfResults = searchEngine.search("tfidf scoring frequency", 10);
        assertFalse(tfidfResults.isEmpty());
        assertEquals(baseUrl + "/pageC", tfidfResults.get(0).url());

        List<SearchResult> concurrencyResults = searchEngine.search("virtual threads crawling", 10);
        assertFalse(concurrencyResults.isEmpty());
        assertEquals(baseUrl + "/pageA", concurrencyResults.get(0).url());
    }

    @Test
    void enforcesMaxDepthAndMaxPagesLimits() {
        // Depth 1 from "/" should crawl only "/" (depth 0) and "/pageA" (depth 1), skipping "/pageB" (depth 2)
        CrawlConfig depthLimitedConfig = CrawlConfig.builder()
                .seedUrls(List.of(baseUrl + "/"))
                .maxDepth(1)
                .maxPages(10)
                .maxConcurrency(2)
                .politenessDelayMs(10)
                .build();

        InvertedIndex depthIndex = new InvertedIndex();
        new CrawlerEngine(depthLimitedConfig, depthIndex).start();
        assertEquals(2, depthIndex.getTotalDocuments());

        // maxPages = 2 should cap total indexed pages at 2 even with deeper maxDepth
        CrawlConfig pageLimitedConfig = CrawlConfig.builder()
                .seedUrls(List.of(baseUrl + "/"))
                .maxDepth(4)
                .maxPages(2)
                .maxConcurrency(4)
                .politenessDelayMs(10)
                .build();

        InvertedIndex pageIndex = new InvertedIndex();
        new CrawlerEngine(pageLimitedConfig, pageIndex).start();
        assertEquals(2, pageIndex.getTotalDocuments());
    }

    @Test
    void apiServerServesCrawlStatsAndSearchEndpoints() throws Exception {
        InvertedIndex index = new InvertedIndex();
        SearchEngine searchEngine = new SearchEngine(index);
        SearchApiServer apiServer = new SearchApiServer(index, searchEngine);
        apiServer.start(0);

        try {
            String apiBase = "http://localhost:" + apiServer.getPort();
            HttpClient client = HttpClient.newHttpClient();

            String payload = """
                    {
                      "seedUrls": ["%s/"],
                      "maxDepth": 3,
                      "maxPages": 10,
                      "politenessDelayMs": 10
                    }
                    """.formatted(baseUrl);

            HttpRequest crawlReq = HttpRequest.newBuilder()
                    .uri(URI.create(apiBase + "/api/crawl"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            HttpResponse<String> crawlRes = client.send(crawlReq, HttpResponse.BodyHandlers.ofString());
            assertEquals(202, crawlRes.statusCode());

            // Wait briefly for the async local crawl to finish
            boolean finished = false;
            for (int i = 0; i < 50; i++) {
                HttpResponse<String> statsRes = client.send(
                        HttpRequest.newBuilder().uri(URI.create(apiBase + "/api/stats")).GET().build(),
                        HttpResponse.BodyHandlers.ofString()
                );
                assertEquals(200, statsRes.statusCode());
                if (statsRes.body().contains("\"pagesIndexed\":4") && statsRes.body().contains("\"isCrawling\":false")) {
                    finished = true;
                    break;
                }
                Thread.sleep(100);
            }
            assertTrue(finished, "Async crawl did not index 4 pages in time");

            HttpResponse<String> searchRes = client.send(
                    HttpRequest.newBuilder().uri(URI.create(apiBase + "/api/search?q=inverted+index&limit=5")).GET().build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertEquals(200, searchRes.statusCode());
            assertTrue(searchRes.body().contains(baseUrl + "/pageB"));
        } finally {
            apiServer.stop();
        }
    }

    private static void sendResponse(
            com.sun.net.httpserver.HttpExchange exchange,
            int statusCode,
            String contentType,
            String body
    ) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType + "; charset=utf-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
