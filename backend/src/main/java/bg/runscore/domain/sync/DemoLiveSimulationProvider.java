package bg.runscore.domain.sync;

import bg.runscore.domain.model.Checkpoint;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.dto.LiveStandingDto;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Simulated live timing feed adapter for testing and school demonstrations.
 * On each sync tick, advances the trailing active runner to their next checkpoint
 * with a realistic pace increment, simulating real-time RFID/GPS mat crossings.
 */
@Component
public class DemoLiveSimulationProvider implements TimingFeedProvider {

    @Override
    public String getProviderKey() {
        return "demo-live-sim";
    }

    @Override
    public String getDisplayName() {
        return "Live Race Feed Simulator (Demo)";
    }

    @Override
    public String getDescription() {
        return "Simulates incoming live checkpoint crossings on each scheduled tick for real-time demos.";
    }

    @Override
    public boolean requiresSourceUrl() {
        return false;
    }

    @Override
    public SyncPayload fetchUpdates(SyncContext context) {
        List<Checkpoint> checkpoints = context.checkpoints().stream()
                .sorted(Comparator.comparingInt(Checkpoint::getOrderIndex))
                .toList();

        if (checkpoints.isEmpty()) {
            return new SyncPayload(List.of(), List.of(), "No checkpoints configured for this distance.");
        }

        List<LiveStandingDto> activeRunners = context.currentLiveStandings().stream()
                .filter(s -> s.bibNumber() != null && !"finished".equalsIgnoreCase(s.status()))
                .toList();

        if (activeRunners.isEmpty()) {
            return new SyncPayload(
                    List.of(),
                    List.of(),
                    "All tracked runners have already crossed the finish line."
            );
        }

        // Advance the runner furthest behind so the leaderboard reshuffles dynamically
        LiveStandingDto target = activeRunners.stream()
                .min(Comparator
                        .comparing(LiveStandingDto::lastCheckpointKm)
                        .thenComparingLong(LiveStandingDto::elapsedMs))
                .orElse(activeRunners.get(0));

        Optional<Checkpoint> nextCpOpt = checkpoints.stream()
                .filter(cp -> cp.getDistanceKm().compareTo(target.lastCheckpointKm()) > 0)
                .findFirst();

        if (nextCpOpt.isEmpty()) {
            return new SyncPayload(
                    List.of(),
                    List.of(),
                    "Runner #" + target.bibNumber() + " is already at the final checkpoint."
            );
        }

        Checkpoint nextCp = nextCpOpt.get();
        BigDecimal segmentKm = nextCp.getDistanceKm().subtract(target.lastCheckpointKm());
        // Estimate realistic trail/road split (~5:35/km = 335s/km, varying slightly by bib hash)
        long secPerKm = 325L + (Math.abs(target.bibNumber().hashCode()) % 35);
        long addedMs = Math.max(60_000L, Math.round(segmentKm.doubleValue() * secPerKm * 1000.0));
        RaceTime nextElapsed = RaceTime.ofMillis(target.elapsedMs() + addedMs);

        ParsedSplitUpdate split = new ParsedSplitUpdate(nextCp.getId(), target.bibNumber(), nextElapsed);
        return new SyncPayload(
                List.of(),
                List.of(split),
                "Bib #" + target.bibNumber() + " (" + target.runnerName() + ") crossed "
                        + nextCp.getName() + " (" + nextCp.getDistanceKm() + " km) at " + nextElapsed.formatClock()
        );
    }
}
