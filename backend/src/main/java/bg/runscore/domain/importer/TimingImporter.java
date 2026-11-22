package bg.runscore.domain.importer;

import java.util.List;

/**
 * Strategy interface for importing race results from external timing providers
 * (CSV exports today; easily extensible to Tracksport, RaceTimingBG, or Race-Tracking feeds).
 */
public interface TimingImporter {

    boolean supports(String format);

    List<ParsedResultRow> parse(String rawContent);
}
