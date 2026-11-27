package bg.runscore.domain.ranking;

import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.ResultStatus;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Endurance / Timed Ultra ranking strategy (Open/Closed extension of {@link RankingStrategy}):
 * ranks 6h/12h/24h timed runs and Backyard Ultra athletes by greatest distance achieved (DESC),
 * then most laps completed (DESC), then official {@link ResultStatus#FINISHED} status first
 * (Last Man Standing ahead of Assist on tied laps), then fastest elapsed time (ASC).
 */
public class DistanceEnduranceRankingStrategy
        implements RankingStrategy<DistanceEnduranceRankingStrategy.EnduranceCandidate> {

    public record EnduranceCandidate(
            String runnerId,
            ResultStatus status,
            BigDecimal distanceAchievedKm,
            Integer lapsCompleted,
            RaceTime finishTime
    ) {
    }

    private static final Comparator<EnduranceCandidate> ENDURANCE_ORDER = Comparator
            .comparing(EnduranceCandidate::distanceAchievedKm, Comparator.reverseOrder())
            .thenComparing(
                    c -> c.lapsCompleted() != null ? c.lapsCompleted() : 0,
                    Comparator.reverseOrder()
            )
            .thenComparingInt(c -> c.status() == ResultStatus.FINISHED ? 0 : 1)
            .thenComparing(
                    EnduranceCandidate::finishTime,
                    Comparator.nullsLast(Comparator.naturalOrder())
            );

    @Override
    public List<RankedItem<EnduranceCandidate>> rank(List<EnduranceCandidate> entries) {
        List<EnduranceCandidate> eligible = entries.stream()
                .filter(e -> e.distanceAchievedKm() != null && e.distanceAchievedKm().compareTo(BigDecimal.ZERO) > 0)
                .sorted(ENDURANCE_ORDER)
                .toList();

        List<RankedItem<EnduranceCandidate>> ranked = new ArrayList<>(eligible.size());
        int currentRank = 0;
        EnduranceCandidate previous = null;
        for (int i = 0; i < eligible.size(); i++) {
            EnduranceCandidate candidate = eligible.get(i);
            boolean tiedWithPrevious = previous != null
                    && previous.distanceAchievedKm().compareTo(candidate.distanceAchievedKm()) == 0
                    && Objects.equals(previous.lapsCompleted(), candidate.lapsCompleted())
                    && (previous.status() == ResultStatus.FINISHED) == (candidate.status() == ResultStatus.FINISHED)
                    && Objects.equals(previous.finishTime(), candidate.finishTime());
            if (!tiedWithPrevious) {
                currentRank = i + 1;
                previous = candidate;
            }
            ranked.add(new RankedItem<>(currentRank, candidate));
        }
        return ranked;
    }
}
