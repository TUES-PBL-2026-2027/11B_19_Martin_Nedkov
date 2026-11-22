package bg.runscore.domain.sync;

import bg.runscore.domain.importer.CsvTimingImporter;
import bg.runscore.domain.importer.ParsedResultRow;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

/**
 * Production-ready automated feed adapter that fetches a remote CSV export URL
 * (e.g., published timing CSV, Google Sheets CSV export, or organizer feed)
 * over HTTP and parses it via {@link CsvTimingImporter}.
 */
@Component
public class HttpCsvFeedProvider implements TimingFeedProvider {

    private final CsvTimingImporter csvTimingImporter;
    private final HttpClient httpClient;

    public HttpCsvFeedProvider(CsvTimingImporter csvTimingImporter) {
        this.csvTimingImporter = csvTimingImporter;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getProviderKey() {
        return "http-csv";
    }

    @Override
    public String getDisplayName() {
        return "Remote HTTP CSV Feed";
    }

    @Override
    public String getDescription() {
        return "Automatically polls an organizer or timing provider CSV URL over HTTP(S) and upserts normalized results.";
    }

    @Override
    public boolean requiresSourceUrl() {
        return true;
    }

    @Override
    public SyncPayload fetchUpdates(SyncContext context) {
        String url = context.sourceUrl();
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("Remote HTTP CSV provider requires a valid sourceUrl");
        }
        URI uri = URI.create(url.trim());
        String scheme = uri.getScheme();
        if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
            throw new IllegalArgumentException("Only http:// and https:// feed URLs are supported");
        }

        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", "RunScoreBG-SyncBot/1.0")
                .GET()
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("Remote feed returned HTTP " + response.statusCode());
            }
            List<ParsedResultRow> rows = csvTimingImporter.parse(response.body());
            return new SyncPayload(
                    rows,
                    List.of(),
                    "Fetched and parsed " + rows.size() + " result rows from " + uri.getHost()
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("HTTP CSV sync interrupted", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to fetch remote CSV feed: " + ex.getMessage(), ex);
        }
    }
}
