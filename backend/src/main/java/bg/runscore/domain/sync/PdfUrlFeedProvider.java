package bg.runscore.domain.sync;

import bg.runscore.domain.importer.ParsedResultRow;
import bg.runscore.domain.importer.PdfTimingImporter;
import bg.runscore.domain.transliteration.BulgarianTransliterator;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Official remote PDF timing adapter ({@code pdf-url}) supporting single or pipe-separated
 * ({@code male.pdf|female.pdf}) official finisher PDF documents using {@link PdfTimingImporter}.
 */
@Component
public class PdfUrlFeedProvider implements TimingFeedProvider {

    private final PdfTimingImporter pdfTimingImporter;
    private final HttpClient httpClient;

    public PdfUrlFeedProvider(PdfTimingImporter pdfTimingImporter) {
        this.pdfTimingImporter = pdfTimingImporter;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(12))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getProviderKey() {
        return "pdf-url";
    }

    @Override
    public String getDisplayName() {
        return "Official PDF Results Feed";
    }

    @Override
    public String getDescription() {
        return "Downloads and parses official finisher PDFs (supports multiple pipe-separated Men/Women PDF URLs).";
    }

    @Override
    public boolean requiresSourceUrl() {
        return true;
    }

    @Override
    public SyncPayload fetchUpdates(SyncContext context) {
        String rawUrls = context.sourceUrl();
        if (rawUrls == null || rawUrls.isBlank()) {
            throw new IllegalArgumentException("PDF URL provider requires at least one https PDF URL");
        }

        String[] parts = rawUrls.split("\\|");
        List<ParsedResultRow> combined = new ArrayList<>();
        Set<String> seenRunners = new HashSet<>();
        Set<String> seenBibs = new HashSet<>();

        for (String part : parts) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) continue;
            byte[] pdfBytes = downloadPdf(URI.create(trimmed));
            List<ParsedResultRow> parsed = pdfTimingImporter.parseBytes(pdfBytes);
            for (ParsedResultRow row : parsed) {
                String norm = BulgarianTransliterator.normalizeName(row.fullName());
                if (norm.isEmpty() || !seenRunners.add(norm)) {
                    continue;
                }
                String safeBib = (row.bibNumber() != null && seenBibs.add(row.bibNumber())) ? row.bibNumber() : null;
                combined.add(new ParsedResultRow(
                        safeBib,
                        row.fullName(),
                        row.gender(),
                        row.birthYear(),
                        row.club(),
                        row.category(),
                        row.status(),
                        row.finishTime(),
                        row.distanceAchievedKm(),
                        row.lapsCompleted(),
                        row.nationality()
                ));
            }
        }

        if (combined.isEmpty()) {
            throw new IllegalStateException("No finisher rows extracted from PDF feed: " + rawUrls);
        }

        return new SyncPayload(
                combined,
                List.of(),
                "Synced " + combined.size() + " official finishers from archive PDF (" + parts.length + " file(s))"
        );
    }

    private byte[] downloadPdf(URI uri) {
        HttpRequest req = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", "RunHub-Sync/1.0 (+https://github.com/MNedkov09/runscore-bg)")
                .GET()
                .build();
        CompletableFuture<HttpResponse<byte[]>> future = httpClient.sendAsync(req, HttpResponse.BodyHandlers.ofByteArray());
        try {
            HttpResponse<byte[]> resp = future.get(30, TimeUnit.SECONDS);
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                throw new IllegalStateException("Official PDF returned HTTP " + resp.statusCode() + " for " + uri);
            }
            return resp.body();
        } catch (TimeoutException ex) {
            future.cancel(true);
            throw new IllegalStateException("Timed out downloading official PDF: " + uri, ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("PDF download interrupted", ex);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            throw new IllegalStateException("Failed downloading official PDF " + uri + ": "
                    + (cause instanceof IOException ? cause.getMessage() : ex.getMessage()), ex);
        }
    }
}
