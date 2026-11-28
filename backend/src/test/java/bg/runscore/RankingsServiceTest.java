package bg.runscore;

import bg.runscore.service.RankingsService;
import bg.runscore.service.RankingsService.DistanceCategory;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RankingsServiceTest {

    @Test
    void mapsAllSupportedDistanceCategories() {
        assertThat(DistanceCategory.fromKey("5k")).isEqualTo(DistanceCategory.FIVE_K);
        assertThat(DistanceCategory.fromKey("10K")).isEqualTo(DistanceCategory.TEN_K);
        assertThat(DistanceCategory.fromKey("half")).isEqualTo(DistanceCategory.HALF);
        assertThat(DistanceCategory.fromKey("marathon")).isEqualTo(DistanceCategory.MARATHON);
        assertThat(DistanceCategory.fromKey("50k")).isEqualTo(DistanceCategory.ULTRA_50K);
        assertThat(DistanceCategory.fromKey("100k")).isEqualTo(DistanceCategory.ULTRA_100K);
    }

    @Test
    void rejectsUnknownCategoryAndInvalidGender() {
        assertThatThrownBy(() -> DistanceCategory.fromKey("cycling"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(RankingsService.normalizeGender("women")).isEqualTo("F");
        assertThat(RankingsService.normalizeGender("M")).isEqualTo("M");
        assertThatThrownBy(() -> RankingsService.normalizeGender("X"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
