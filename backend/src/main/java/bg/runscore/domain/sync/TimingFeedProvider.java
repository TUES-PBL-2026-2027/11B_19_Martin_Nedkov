package bg.runscore.domain.sync;

/**
 * Adapter / Strategy interface for automated timing data providers.
 * New Bulgarian timing integrations (e.g., Tracksport, RaceTimingBG, Race-Tracking, 5kmrun)
 * simply implement this interface and register as a Spring component without modifying the scheduler.
 */
public interface TimingFeedProvider {

    String getProviderKey();

    String getDisplayName();

    String getDescription();

    boolean requiresSourceUrl();

    SyncPayload fetchUpdates(SyncContext context);
}
