package bg.runscore.domain.discovery;

import java.util.List;

/**
 * Strategy / Adapter interface for automatic Bulgarian race calendar & results discovery.
 * Implementations crawl public race calendars or event indexes and return normalized
 * {@link DiscoveredRace} entries ready to be upserted into PostgreSQL.
 */
public interface RaceDiscoverySource {

    String getSourceKey();

    String getDisplayName();

    List<DiscoveredRace> discoverRaces(int maxEvents);

    /**
     * Optional multi-year historical archive crawl (defaulting to current discovery).
     * Concrete calendar/archive sources override this to backfill multi-year Bulgarian editions.
     */
    default List<DiscoveredRace> discoverHistoricalArchive(int yearsBack, int maxEvents) {
        return discoverRaces(maxEvents);
    }
}
