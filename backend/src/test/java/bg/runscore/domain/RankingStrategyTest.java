package bg.runscore.domain;

import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.ResultStatus;
import bg.runscore.domain.ranking.LiveCheckpointRankingStrategy;
import bg.runscore.domain.ranking.RankingStrategy;
import bg.runscore.domain.ranking.StandardFinishRankingStrategy;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RankingStrategyTest {

    @Test
    void standardFinishStrategyHandlesTiesAndExcludesDnf() {
        var strategy = new StandardFinishRankingStrategy();
        var ranked = strategy.rank(List.of(
                new StandardFinishRankingStrategy.FinishCandidate("r1", ResultStatus.FINISHED, RaceTime.parse("20:00")),
                new StandardFinishRankingStrategy.FinishCandidate("r2", ResultStatus.FINISHED, RaceTime.parse("18:30")),
                new StandardFinishRankingStrategy.FinishCandidate("r3", ResultStatus.FINISHED, RaceTime.parse("20:00")),
                new StandardFinishRankingStrategy.FinishCandidate("r4", ResultStatus.DNF, null),
                new StandardFinishRankingStrategy.FinishCandidate("r5", ResultStatus.FINISHED, RaceTime.parse("21:10"))
        ));

        assertThat(ranked).hasSize(4);
        assertThat(ranked.stream().map(RankingStrategy.RankedItem::rank)).containsExactly(1, 2, 2, 4);
        assertThat(ranked.get(0).item().runnerId()).isEqualTo("r2");
    }

    @Test
    void liveCheckpointStrategyOrdersFarthestCheckpointFirst() {
        var strategy = new LiveCheckpointRankingStrategy();
        var ranked = strategy.rank(List.of(
                new LiveCheckpointRankingStrategy.LiveCandidate("703", 2, RaceTime.parse("02:49:00")),
                new LiveCheckpointRankingStrategy.LiveCandidate("702", 3, RaceTime.parse("04:52:00")),
                new LiveCheckpointRankingStrategy.LiveCandidate("701", 3, RaceTime.parse("04:41:00"))
        ));

        assertThat(ranked).extracting(r -> r.item().bibNumber())
                .containsExactly("701", "702", "703");
        assertThat(ranked).extracting(RankingStrategy.RankedItem::rank)
                .containsExactly(1, 2, 3);
    }
}
