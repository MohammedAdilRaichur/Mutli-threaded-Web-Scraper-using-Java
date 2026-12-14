package com.crawler.engine;

import com.crawler.index.InvertedIndex;
import org.jsoup.HttpStatusException;
import org.jsoup.Jsoup;
import org.jsoup.UnsupportedMimeTypeException;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Fetches and parses HTML documents using Jsoup.
 */
public class PageFetcher {

    private static final Logger log = LoggerFactory.getLogger(PageFetcher.class);

    private final String userAgent;
    private final int requestTimeoutMs;

    public PageFetcher(String userAgent, int requestTimeoutMs) {
        this.userAgent = userAgent;
        this.requestTimeoutMs = requestTimeoutMs;
    }

    /**
     * Fetches the given URL, extracting title, truncated body text, and absolute outgoing links.
     */
    public Optional<FetchedPage> fetch(String url) {
        try {
            Document doc = Jsoup.connect(url)
                    .userAgent(userAgent)
                    .timeout(requestTimeoutMs)
                    .followRedirects(true)
                    .get();

            String title = doc.title() != null ? doc.title().trim() : "";
            String bodyText = doc.body() != null ? doc.body().text() : "";
            if (bodyText.length() > InvertedIndex.MAX_CONTENT_LENGTH) {
                bodyText = bodyText.substring(0, InvertedIndex.MAX_CONTENT_LENGTH);
            }

            Elements anchorElements = doc.select("a[href]");
            List<String> outgoingLinks = new ArrayList<>(anchorElements.size());
            for (Element anchor : anchorElements) {
                String absHref = anchor.attr("abs:href");
                if (absHref != null && !absHref.isBlank()) {
                    outgoingLinks.add(absHref);
                }
            }

            return Optional.of(new FetchedPage(url, title, bodyText, outgoingLinks));
        } catch (HttpStatusException e) {
            log.debug("HTTP {} fetching {}", e.getStatusCode(), url);
        } catch (UnsupportedMimeTypeException e) {
            log.debug("Unsupported MIME type ({}) at {}", e.getMimeType(), url);
        } catch (IOException e) {
            log.debug("IO error fetching {}: {}", url, e.getMessage());
        } catch (Exception e) {
            log.warn("Unexpected error fetching {}: {}", url, e.getMessage());
        }
        return Optional.empty();
    }

    /**
     * Parsed representation of a fetched web page prior to indexing.
     */
    public record FetchedPage(
            String url,
            String title,
            String content,
            List<String> outgoingLinks
    ) {
    }
}
