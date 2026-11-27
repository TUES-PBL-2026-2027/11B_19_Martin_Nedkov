package bg.runscore.domain.importer;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Strategy interface for importing race results from external timing formats
 * (CSV/TSV, PDF protocols, etc.). Adding a new format requires creating one new
 * {@code @Component} implementing this interface without modifying {@code TimingService}
 * (Open/Closed Principle).
 */
public interface TimingImporter {

    boolean supports(String format);

    List<ParsedResultRow> parse(String rawContent);

    /**
     * Parses raw binary uploads (e.g. PDF documents or UTF-8 text files).
     * Text-based importers inherit the UTF-8 default implementation automatically.
     */
    default List<ParsedResultRow> parseBytes(byte[] rawBytes) {
        if (rawBytes == null || rawBytes.length == 0) {
            throw new IllegalArgumentException("Uploaded file is empty");
        }
        return parse(new String(rawBytes, StandardCharsets.UTF_8));
    }
}
