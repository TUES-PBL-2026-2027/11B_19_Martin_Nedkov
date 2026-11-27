package bg.runscore.domain;

import bg.runscore.domain.importer.CsvTimingImporter;
import bg.runscore.domain.importer.ParsedResultRow;
import bg.runscore.domain.importer.PdfTimingImporter;
import bg.runscore.domain.importer.TimingImporter;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.Race;
import bg.runscore.domain.model.RaceDistance;
import bg.runscore.domain.model.RaceStatus;
import bg.runscore.domain.model.RaceSurface;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.ResultStatus;
import bg.runscore.domain.model.RoadRace;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies SOLID / Open-Closed Principle ("new type without modifying an existing working class")
 * across TimingImporter strategies and the polymorphic Race registry.
 */
class SolidOcpArchitectureTest {

    @Test
    void timingImportersSupportPolymorphicDispatchAndNewFormatsWithoutModifyingExistingClasses() {
        TimingImporter customJsonImporter = new TimingImporter() {
            @Override
            public boolean supports(String format) {
                return "json".equalsIgnoreCase(format);
            }

            @Override
            public List<ParsedResultRow> parse(String rawContent) {
                return List.of(new ParsedResultRow(
                        "77", "Test Athlete", Gender.M, 1998, "RunHub", "M",
                        ResultStatus.FINISHED, RaceTime.parse("00:35:00")
                ));
            }
        };

        List<TimingImporter> registered = List.of(
                new CsvTimingImporter(),
                new PdfTimingImporter(),
                customJsonImporter
        );

        TimingImporter csv = registered.stream().filter(i -> i.supports("csv")).findFirst().orElseThrow();
        TimingImporter pdf = registered.stream().filter(i -> i.supports("pdf")).findFirst().orElseThrow();
        TimingImporter json = registered.stream().filter(i -> i.supports("json")).findFirst().orElseThrow();

        assertThat(csv).isInstanceOf(CsvTimingImporter.class);
        assertThat(pdf).isInstanceOf(PdfTimingImporter.class);
        assertThat(json.parseBytes("{}".getBytes(StandardCharsets.UTF_8)))
                .hasSize(1)
                .first()
                .extracting(ParsedResultRow::fullName)
                .isEqualTo("Test Athlete");
    }

    @Test
    void raceRegistryAllowsRegisteringNewRaceBehaviorWithoutModifyingRaceFactory() {
        try {
            Race.registerRaceType(RaceSurface.ROAD, (id, slug, name, city, region, startDate, status,
                                                     organizerName, websiteUrl, registrationUrl, timingSourceUrl,
                                                     distances, seriesId, seriesSlug, seriesName, editionYear, editionsCount) ->
                    new RoadRace(id, slug, name, city, region, startDate, status,
                            organizerName, websiteUrl, registrationUrl, timingSourceUrl, distances,
                            seriesId, seriesSlug, seriesName, editionYear, editionsCount) {
                        @Override
                        public String getSurfaceBadge() {
                            return "Custom Road Extension";
                        }
                    });

            Race custom = Race.create(
                    UUID.randomUUID(), "ocp-test", "OCP Road Test", "Sofia", "Sofia-grad",
                    OffsetDateTime.now(), RaceSurface.ROAD, RaceStatus.UPCOMING,
                    null, null, null, null,
                    List.of(new RaceDistance(UUID.randomUUID(), UUID.randomUUID(), "10 km", new BigDecimal("10.0"), 50, null))
            );
            assertThat(custom.getSurfaceBadge()).isEqualTo("Custom Road Extension");
        } finally {
            // Restore standard RoadRace constructor so other tests remain isolated
            Race.registerRaceType(RaceSurface.ROAD, RoadRace::new);
        }
    }
}
