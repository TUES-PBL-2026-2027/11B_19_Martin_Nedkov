package bg.runscore.domain;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.ranking.PerformanceIndexCalculator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PerformanceIndexCalculatorTest {

    @Test
    void worldTop10ReferenceScores100Percent() {
        double male5k = PerformanceIndexCalculator.computePerformancePct(Gender.M, 5.0, 0, 759_000L);
        double female5k = PerformanceIndexCalculator.computePerformancePct(Gender.F, 5.0, 0, 842_000L);

        assertThat(male5k).isCloseTo(100.0, within(0.1));
        assertThat(female5k).isCloseTo(100.0, within(0.1));
        assertThat(PerformanceIndexCalculator.toIndexPoints(male5k)).isEqualTo(1000);
        assertThat(PerformanceIndexCalculator.tierLabel(male5k)).isEqualTo("World Class");
    }

    @Test
    void maleAndFemaleEquivalentTimesRoundTripCleanly() {
        long woman20Min5k = 20 * 60 * 1000L;
        long maleEquiv = PerformanceIndexCalculator.convertOppositeGenderTimeMs(woman20Min5k, Gender.F, 5.0);
        long backToWoman = PerformanceIndexCalculator.convertOppositeGenderTimeMs(maleEquiv, Gender.M, 5.0);

        // Woman 20:00 5K should be ~18:01 male equivalent
        assertThat(maleEquiv).isBetween(17 * 60 * 1000L + 50_000L, 18 * 60 * 1000L + 15_000L);
        assertThat(Math.abs(backToWoman - woman20Min5k)).isLessThan(2000L);

        // Both should have the exact same Performance %Top10!
        double womanPct = PerformanceIndexCalculator.computePerformancePct(Gender.F, 5.0, 0, woman20Min5k);
        double manPct = PerformanceIndexCalculator.computePerformancePct(Gender.M, 5.0, 0, maleEquiv);
        assertThat(womanPct).isCloseTo(manPct, within(0.2));
    }

    @Test
    void trailElevationIncreasesEffortAndPerformanceScore() {
        long twoHour21k = 2 * 3600 * 1000L;
        double flatScore = PerformanceIndexCalculator.computePerformancePct(Gender.M, 21.1, 0, twoHour21k);
        double mountainScore = PerformanceIndexCalculator.computePerformancePct(Gender.M, 21.1, 800, twoHour21k);

        assertThat(mountainScore).isGreaterThan(flatScore);
        assertThat(PerformanceIndexCalculator.effortDistanceKm(21.1, 800)).isCloseTo(29.1, within(0.01));
    }

    @Test
    void equivalentTimeScalesAcrossDistances() {
        long equiv10k = PerformanceIndexCalculator.equivalentTimeMs(70.0, Gender.M, 10.0);
        long equivHalf = PerformanceIndexCalculator.equivalentTimeMs(70.0, Gender.M, 21.1);

        // 70% of 26:23 (1583s) = ~37:41 10K
        assertThat(equiv10k).isBetween(37 * 60 * 1000L, 38 * 60 * 1000L + 30_000L);
        assertThat(equivHalf).isGreaterThan(equiv10k * 2);
    }
}
