package bg.runscore.domain.ranking;

import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.ResultStatus;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Standard finish-line ranking strategy: ranks finished runners by fastest finish time
 * using competition ranking (tied times share the same rank, e.g., 1, 2, 2, 4).
 */
public class StandardFinishRankingStrategy
        implements RankingStrategy<StandardFinishRankingStrategy.FinishCandidate> {

    public record FinishCandidate(String runnerId, ResultStatus status, RaceTime finishTime) {
    }

    @Override
    public List<RankedItem<FinishCandidate>> rank(List<FinishCandidate> entries) {
        List<FinishCandidate> finished = entries.stream()
                .filter(e -> e.status() == ResultStatus.FINISHED && e.finishTime() != null)
                .sorted(Comparator.comparing(FinishCandidate::finishTime))
                .toList();

        List<RankedItem<FinishCandidate>> ranked = new ArrayList<>(finished.size());
        int currentRank = 0;
        RaceTime previousTime = null;
        for (int i = 0; i < finished.size(); i++) {
            FinishCandidate candidate = finished.get(i);
            if (previousTime == null || !candidate.finishTime().equals(previousTime)) {
                currentRank = i + 1;
                previousTime = candidate.finishTime();
            }
            ranked.add(new RankedItem<>(currentRank, candidate));
        }
        return ranked;
    }
}
