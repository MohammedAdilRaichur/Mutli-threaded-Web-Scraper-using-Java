# Multi-Threaded Web Crawler & Search Indexer

A concurrent, polite web crawler and in-memory inverted-index search engine built with Java 21 virtual threads, Jsoup, and Javalin.

## Features

- **Concurrent Crawling**: Uses Java 21 `Executors.newVirtualThreadPerTaskExecutor()` bounded by a `Semaphore` (`maxConcurrency`).
- **Politeness & `robots.txt`**: Parses and caches `robots.txt` `Disallow:` rules per host and enforces per-domain crawl delays without blocking parallel crawling across different hosts.
- **URL Normalization & Deduplication**: Strips fragments, lowercases scheme/host, trims trailing slashes, filters non-HTTP(S) and binary/static asset URLs, and deduplicates before queuing.
- **Thread-Safe Inverted Index**: Concurrent `ConcurrentHashMap`-backed postings with stop-word removal, 2x title weighting, and memory-safe body truncation (100,000 chars max).
- **TF-IDF Search**: Ranks matching pages using TF-IDF scoring and generates contextual ~160-character snippets.
- **REST API & CLI**: Javalin server on port `8080` with optional startup CLI flags.

## Prerequisites

- **Java 21+** (`java -version`)
- **Apache Maven 3.8+** (`mvn -version`)

## How to Run This Project

All commands below should be run from the `web-crawler-indexer` directory:

```bash
cd web-crawler-indexer
```

### 1. Build and Run Tests

Compile the project and run the JUnit 5 unit and integration tests:

```bash
mvn test
```

### 2. Start the Search Server

Start the Javalin REST API server on port `8080` (you can then trigger crawls via HTTP):

```bash
mvn compile exec:java
```

### 3. Start the Server with an Immediate CLI Crawl

Pass `--seed` (and optional crawl flags) to start the REST API server and immediately crawl on startup:

```bash
mvn compile exec:java -Dexec.args="--seed https://example.com --depth 2 --pages 50"
```

You can also pass multiple seeds or restrict crawling to the seed domain:

```bash
mvn compile exec:java -Dexec.args="--seed https://example.com,https://iana.org --depth 1 --pages 25 --same-domain"
```

#### CLI Options

| Flag | Description | Default |
| --- | --- | --- |
| `--seed <url>` | Seed URL (repeatable or comma-separated) | none |
| `--depth <n>` | Maximum crawl depth | `2` |
| `--pages <n>` | Maximum pages to crawl | `100` |
| `--concurrency <n>` | Max concurrent fetches | `10` |
| `--delay <ms>` | Per-domain politeness delay in ms | `500` |
| `--same-domain` | Restrict crawl to seed domains | `false` |
| `--port <n>` | REST API HTTP port | `8080` |

Press `Ctrl+C` to gracefully stop the crawler and API server.

### 4. Use the REST API

Once the server is running on `http://localhost:8080`:

- **Start a crawl (`POST /api/crawl`)** — returns `202 Accepted`:

  ```bash
  curl -X POST http://localhost:8080/api/crawl \
    -H "Content-Type: application/json" \
    -d '{"seedUrls": ["https://example.com"], "maxDepth": 2, "maxPages": 50}'
  ```

- **Check crawl & index statistics (`GET /api/stats`)**:

  ```bash
  curl http://localhost:8080/api/stats
  ```

  Example response:

  ```json
  {
    "pagesIndexed": 12,
    "uniqueTerms": 438,
    "isCrawling": false
  }
  ```

- **Search indexed pages (`GET /api/search?q=<query>&limit=10`)**:

  ```bash
  curl "http://localhost:8080/api/search?q=example+domain&limit=10"
  ```
