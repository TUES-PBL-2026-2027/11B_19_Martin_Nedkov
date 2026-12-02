package bg.runscore.domain;

import bg.runscore.domain.importer.ResultSanityValidator;
import bg.runscore.domain.model.CrossCountryRace;
import bg.runscore.domain.model.Race;
import bg.runscore.domain.model.RaceDistance;
import bg.runscore.domain.model.RaceSeriesNormalizer;
import bg.runscore.domain.model.RaceStatus;
import bg.runscore.domain.model.RaceSurface;
import bg.runscore.domain.model.RaceTime;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RaceSeriesAndSanityTest {

    @Test
    void createsCrossCountryRaceAndDispatchesPolymorphicDifficulty() {
        UUID raceId = UUID.randomUUID();
        RaceDistance tenKm = new RaceDistance(
                UUID.randomUUID(), raceId, "10 km", new BigDecimal("10.00"), 180, OffsetDateTime.now()
        );

        Race xc = Race.create(raceId, "xc-test", "Национален крос 2026", "Sofia", "Sofia-grad",
                OffsetDateTime.now(), RaceSurface.CROSS_COUNTRY, RaceStatus.UPCOMING,
                "БФЛА", null, null, null, List.of(tenKm));
        Race road = Race.create(raceId, "road-test", "Road 10K", "Sofia", "Sofia-grad",
                OffsetDateTime.now(), RaceSurface.ROAD, RaceStatus.UPCOMING,
                null, null, null, null, List.of(tenKm));
        Race trail = Race.create(raceId, "trail-test", "Trail 10K", "Sofia", "Sofia-grad",
                OffsetDateTime.now(), RaceSurface.TRAIL, RaceStatus.UPCOMING,
                null, null, null, null, List.of(tenKm));

        assertThat(xc).isInstanceOf(CrossCountryRace.class);
        assertThat(xc.getSurface()).isEqualTo(RaceSurface.CROSS_COUNTRY);
        assertThat(xc.getSurfaceBadge()).isEqualTo("Cross Country");
        assertThat(RaceSurface.fromDbValue("cross-country")).isEqualTo(RaceSurface.CROSS_COUNTRY);
        assertThat(RaceSurface.fromDbValue("xc")).isEqualTo(RaceSurface.CROSS_COUNTRY);

        assertThat(xc.calculateMaxDifficultyIndex())
                .isGreaterThanOrEqualTo(road.calculateMaxDifficultyIndex())
                .isLessThanOrEqualTo(trail.calculateMaxDifficultyIndex());
    }

    @Test
    void normalizesRecurringBulgarianAndEnglishRaceEditionsIntoSingleSeries() {
        var run671 = RaceSeriesNormalizer.deriveSeries("5kmrun Южен Парк №671", "5kmrun-671");
        var run612 = RaceSeriesNormalizer.deriveSeries("5kmrun Южен парк #612", "5kmrun-612");
        assertThat(run671.slug()).isEqualTo("5kmrun-yuzhen-park");
        assertThat(run612.slug()).isEqualTo(run671.slug());

        var sofia2026 = RaceSeriesNormalizer.deriveSeries("Sofia Marathon 2026", "sofia-marathon-2026");
        var sofia2025 = RaceSeriesNormalizer.deriveSeries("Sofia Marathon 2025", "sofia-marathon-2025");
        assertThat(sofia2026.slug()).isEqualTo("sofia-marathon");
        assertThat(sofia2026.name()).isEqualTo("Sofia Marathon");
        assertThat(sofia2025.slug()).isEqualTo(sofia2026.slug());

        var buhovo26 = RaceSeriesNormalizer.deriveSeries("Buhovo Half Marathon'26", "buhovo-26");
        assertThat(buhovo26.slug()).isEqualTo("buhovo-half-marathon");
        assertThat(buhovo26.name()).isEqualTo("Buhovo Half Marathon");

        var thracian = RaceSeriesNormalizer.deriveSeries("Тракийски царе - Маратон I 2026", "thracian-2026");
        assertThat(thracian.name()).isEqualTo("Тракийски царе - Маратон");
    }

    @Test
    void rejectsNonRunningDisciplinesAndSubWorldRecordCyclingPaces() {
        assertThat(ResultSanityValidator.isNonRunningRoute("ЛОЗАРСКИ ПЪТИЩА Bike & Run 2026")).isTrue();
        assertThat(ResultSanityValidator.isNonRunningRoute("mtb-50km")).isTrue();
        assertThat(ResultSanityValidator.isNonRunningRoute("mtv-45-km")).isTrue();
        assertThat(ResultSanityValidator.isNonRunningRoute("МТБ 63 км")).isTrue();
        assertThat(ResultSanityValidator.isNonRunningRoute("Велообиколка Витоша 100")).isTrue();
        assertThat(ResultSanityValidator.isNonRunningRoute("Дуатлон Пловдив")).isTrue();
        assertThat(ResultSanityValidator.isNonRunningRoute("42km Щафета")).isTrue();
        assertThat(ResultSanityValidator.isNonRunningRoute("Vitosha 100 Trail Run")).isFalse();
        assertThat(ResultSanityValidator.isNonRunningRoute("5kmrun Южен Парк")).isFalse();

        // Cycling speeds (impossible for human runners) must be rejected
        assertThat(ResultSanityValidator.isPlausibleRunningTime(
                new BigDecimal("50.00"), RaceTime.parse("01:30:00")
        )).isFalse();
        assertThat(ResultSanityValidator.isPlausibleRunningTime(
                new BigDecimal("10.00"), RaceTime.parse("00:22:00")
        )).isFalse();
        assertThat(ResultSanityValidator.isPlausibleRunningTime(
                new BigDecimal("21.10"), RaceTime.parse("00:48:00")
        )).isFalse();

        // Legitimate elite & amateur running times must pass
        assertThat(ResultSanityValidator.isPlausibleRunningTime(
                new BigDecimal("5.00"), RaceTime.parse("00:13:10")
        )).isTrue();
        assertThat(ResultSanityValidator.isPlausibleRunningTime(
                new BigDecimal("10.00"), RaceTime.parse("00:28:45")
        )).isTrue();
        assertThat(ResultSanityValidator.isPlausibleRunningTime(
                new BigDecimal("21.10"), RaceTime.parse("01:02:30")
        )).isTrue();
        assertThat(ResultSanityValidator.isPlausibleRunningTime(
                new BigDecimal("42.20"), RaceTime.parse("02:08:00")
        )).isTrue();
        assertThat(ResultSanityValidator.isPlausibleRunningTime(
                new BigDecimal("100.00"), RaceTime.parse("08:45:00")
        )).isTrue();
        assertThat(ResultSanityValidator.isPlausibleRunningTime(
                new BigDecimal("10.00"), null
        )).isTrue();
    }

    @Test
    void guardsAgainstCorruptedChipTimesWhilePreservingLegitimateNetTimes() {
        RaceTime winner = RaceTime.parse("01:05:36");

        // Sofia 2023 #15: gun 01:19:27, corrupted chip 01:03:39 -> must fall back to gun 01:19:27
        assertThat(ResultSanityValidator.selectReliableFinishTime(
                RaceTime.parse("01:19:27"),
                RaceTime.parse("01:03:39"),
                15,
                winner
        ).formatClock()).isEqualTo("01:19:27");

        // Rank > 1 beating official winner even with small delta -> fall back to gun
        assertThat(ResultSanityValidator.selectReliableFinishTime(
                RaceTime.parse("01:06:00"),
                RaceTime.parse("01:05:10"),
                2,
                winner
        ).formatClock()).isEqualTo("01:06:00");

        // Chip slower than gun by >5s -> fall back to gun
        assertThat(ResultSanityValidator.selectReliableFinishTime(
                RaceTime.parse("00:40:00"),
                RaceTime.parse("00:41:00"),
                10,
                null
        ).formatClock()).isEqualTo("00:40:00");

        // Legitimate 30s start-corral net time behind gun -> keep chip
        assertThat(ResultSanityValidator.selectReliableFinishTime(
                RaceTime.parse("01:40:30"),
                RaceTime.parse("01:40:00"),
                120,
                winner
        ).formatClock()).isEqualTo("01:40:00");
    }

    @Test
    void normalizesNationalityCodesToIoc() {
        assertThat(ResultSanityValidator.normalizeNationality("bg")).isEqualTo("BUL");
        assertThat(ResultSanityValidator.normalizeNationality("BGR")).isEqualTo("BUL");
        assertThat(ResultSanityValidator.normalizeNationality("Bulgaria")).isEqualTo("BUL");
        assertThat(ResultSanityValidator.normalizeNationality("ke")).isEqualTo("KEN");
        assertThat(ResultSanityValidator.normalizeNationality("ETH")).isEqualTo("ETH");
        assertThat(ResultSanityValidator.normalizeNationality("-")).isNull();
        assertThat(ResultSanityValidator.normalizeNationality("  ")).isNull();
    }

    @Test
    void overridesKnownForeignAthletesRegisteredAsBulgarian() {
        assertThat(ResultSanityValidator.findKnownForeignNationalityOverride("ismail ssenyange")).isEqualTo("UGA");
        assertThat(ResultSanityValidator.findKnownForeignNationalityOverride("Исмаил ССЕНАНДЖИ")).isEqualTo("UGA");
        assertThat(ResultSanityValidator.findKnownForeignNationalityOverride("ismail ssenadzhi")).isEqualTo("UGA");
        assertThat(ResultSanityValidator.resolveNationality("ismail ssenyange", "BG")).isEqualTo("UGA");
        assertThat(ResultSanityValidator.resolveNationality("Исмаил ССЕНАНДЖИ", null)).isEqualTo("UGA");

        assertThat(ResultSanityValidator.resolveNationality("filipo trevizani", "BUL")).isEqualTo("ITA");
        assertThat(ResultSanityValidator.resolveNationality("ahmed nasaf", "BG")).isEqualTo("ITA");
        assertThat(ResultSanityValidator.resolveNationality("marija vrajic", null)).isEqualTo("CRO");
        assertThat(ResultSanityValidator.resolveNationality("agnieszka kujach", null)).isEqualTo("POL");
        assertThat(ResultSanityValidator.resolveNationality("siylwia kolecka", null)).isEqualTo("POL");

        assertThat(ResultSanityValidator.findKnownForeignNationalityOverride("ivo balabanov")).isNull();
        assertThat(ResultSanityValidator.resolveNationality("ivo balabanov", "BG")).isEqualTo("BUL");
    }
}
