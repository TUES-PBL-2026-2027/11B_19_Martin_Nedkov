package bg.runscore.domain.ranking;

import bg.runscore.domain.model.RaceTime;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Live race ranking strategy: orders active runners by farthest checkpoint reached first,
 * then by fastest elapsed time at that checkpoint.
 */
public class LiveCheckpointRankingStrategy
        implements RankingStrategy<LiveCheckpointRankingStrategy.LiveCandidate> {

    public record LiveCandidate(String bibNumber, int checkpointOrder, RaceTime elapsedTime) {
    }

    @Override
    public List<RankedItem<LiveCandidate>> rank(List<LiveCandidate> entries) {
        List<LiveCandidate> sorted = entries.stream()
                .filter(e -> e.elapsedTime() != null && e.checkpointOrder() > 0)
                .sorted(Comparator
                        .comparingInt(LiveCandidate::checkpointOrder).reversed()
                        .thenComparing(LiveCandidate::elapsedTime))
                .toList();

        List<RankedItem<LiveCandidate>> ranked = new ArrayList<>(sorted.size());
        int currentRank = 0;
        LiveCandidate previous = null;
        for (int i = 0; i < sorted.size(); i++) {
            LiveCandidate candidate = sorted.get(i);
            boolean tiedWithPrevious = previous != null
                    && previous.checkpointOrder() == candidate.checkpointOrder()
                    && previous.elapsedTime().equals(candidate.elapsedTime());
            if (!tiedWithPrevious) {
                currentRank = i + 1;
                previous = candidate;
            }
            ranked.add(new RankedItem<>(currentRank, candidate));
        }
        return ranked;
    }
}
