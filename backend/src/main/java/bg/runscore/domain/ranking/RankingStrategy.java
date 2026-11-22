package bg.runscore.domain.ranking;

import java.util.List;

/**
 * Strategy Pattern interface for computing rankings across different race modes
 * (e.g., official finish-line rankings vs. live checkpoint standings).
 */
public interface RankingStrategy<T> {

    List<RankedItem<T>> rank(List<T> entries);

    record RankedItem<T>(int rank, T item) {
    }
}
