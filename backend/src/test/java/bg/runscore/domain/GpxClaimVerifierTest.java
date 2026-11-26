package bg.runscore.domain;

import bg.runscore.domain.claim.GpxClaimVerifier;
import bg.runscore.dto.RunnerHistoryDto;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GpxClaimVerifierTest {

    private final List<RunnerHistoryDto> sampleHistory = List.of(
            new RunnerHistoryDto(
                    "5kmrun-yuzhen-park-671",
                    "5kmrun Южен Парк №671",
                    OffsetDateTime.parse("2026-11-21T09:00:00+02:00"),
                    "5 km",
                    new BigDecimal("5.00"),
                    "42819",
                    "finished",
                    "00:20:00",
                    "4:00",
                    8,
                    7,
                    "M 18-39"
            )
    );

    @Test
    void verifiesMatchingGpxTrackOnDateDistanceAndFinishTime() {
        // 5.00 km in 20:00 on 2026-11-21 starting at 07:00 UTC (09:00 Europe/Sofia)
        String gpx = buildSyntheticGpx("2026-11-21T07:00:00Z", 5.02, 1205, 40);

        GpxClaimVerifier.GpxVerificationResult result = GpxClaimVerifier.verifyAgainstHistory(gpx, sampleHistory);

        assertThat(result.matched()).isTrue();
        assertThat(result.matchedRaceName()).isEqualTo("5kmrun Южен Парк №671");
        assertThat(result.trackSummary().distanceKm()).isBetween(4.9, 5.15);
    }

    @Test
    void rejectsWrongDateWrongDistanceOrMismatchedFinishTime() {
        // Wrong date
        String wrongDate = buildSyntheticGpx("2026-11-14T07:00:00Z", 5.0, 1200, 30);
        assertThat(GpxClaimVerifier.verifyAgainstHistory(wrongDate, sampleHistory).matched()).isFalse();

        // Wrong distance on same day (10 km instead of 5 km)
        String wrongDistance = buildSyntheticGpx("2026-11-21T07:00:00Z", 10.0, 2400, 40);
        assertThat(GpxClaimVerifier.verifyAgainstHistory(wrongDistance, sampleHistory).matched()).isFalse();

        // Same date & distance, but 31:00 finish time (cannot steal someone else's 20:00 profile)
        String stolenSlowGpx = buildSyntheticGpx("2026-11-21T07:00:00Z", 5.0, 1860, 40);
        assertThat(GpxClaimVerifier.verifyAgainstHistory(stolenSlowGpx, sampleHistory).matched()).isFalse();
    }

    @Test
    void rejectsCyclingSpeedTooFewPointsAndXxePayloads() {
        // Cycling speed: 5 km in 8 minutes (1:36/km)
        String cyclingGpx = buildSyntheticGpx("2026-11-21T07:00:00Z", 5.0, 480, 30);
        assertThatThrownBy(() -> GpxClaimVerifier.verifyAgainstHistory(cyclingGpx, sampleHistory))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("human running pace");

        // Too few trackpoints
        String tinyGpx = buildSyntheticGpx("2026-11-21T07:00:00Z", 5.0, 1200, 4);
        assertThatThrownBy(() -> GpxClaimVerifier.parseGpx(tinyGpx))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least 10");

        // XXE attack attempt must be rejected
        String xxe = """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
                <gpx version="1.1"><trk><trkseg><trkpt lat="42.6" lon="23.3"><time>2026-11-21T07:00:00Z</time></trkpt></trkseg></trk></gpx>
                """;
        assertThatThrownBy(() -> GpxClaimVerifier.parseGpx(xxe))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private String buildSyntheticGpx(String startIso, double totalKm, long totalSeconds, int pointCount) {
        Instant start = Instant.parse(startIso);
        // 1 degree of latitude is ~111.195 km
        double degPerStep = (totalKm / (pointCount - 1)) / 111.195;
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
        sb.append("<gpx version=\"1.1\" xmlns=\"http://www.topografix.com/GPX/1/1\"><trk><trkseg>");
        for (int i = 0; i < pointCount; i++) {
            double lat = 42.6650 + (i * degPerStep);
            double lon = 23.3110;
            Instant ts = start.plusSeconds((totalSeconds * i) / (pointCount - 1));
            sb.append(String.format(Locale.ROOT,
                    "<trkpt lat=\"%.6f\" lon=\"%.6f\"><time>%s</time></trkpt>",
                    lat, lon, ts.toString()));
        }
        sb.append("</trkseg></trk></gpx>");
        return sb.toString();
    }
}
