package bg.runscore.domain;

import bg.runscore.domain.auth.JwtTokenService;
import bg.runscore.domain.strava.StravaClaimMatcher;
import bg.runscore.domain.strava.StravaClaimMatcher.StravaActivitySample;
import bg.runscore.dto.RunnerHistoryDto;
import bg.runscore.service.RunnerClaimService;
import bg.runscore.service.UnauthorizedException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClaimVerificationTest {

    private final List<RunnerHistoryDto> sampleHistory = List.of(
            new RunnerHistoryDto(
                    "5kmrun-yuzhen-park-671",
                    "5kmrun Южен Парк №671",
                    OffsetDateTime.parse("2026-11-21T09:00:00+02:00"),
                    "5 km",
                    new BigDecimal("5.00"),
                    "42819",
                    "finished",
                    "00:19:42",
                    "3:56",
                    8,
                    7,
                    "M 18-39"
            ),
            new RunnerHistoryDto(
                    "ts-trakiiski-care-maraton-i-2026",
                    "Тракийски царе - Маратон I 2026",
                    OffsetDateTime.parse("2026-10-04T09:55:00+03:00"),
                    "24 km",
                    new BigDecimal("24.00"),
                    "468",
                    "finished",
                    "01:40:26",
                    "4:11",
                    1,
                    1,
                    "Мъже"
            )
    );

    @Test
    void bibVerificationMatchesExactOrHashPrefixedBibOrFiveKmId() {
        assertThat(RunnerClaimService.matchesBibOrFiveKmId("42819", sampleHistory)).isTrue();
        assertThat(RunnerClaimService.matchesBibOrFiveKmId("#468", sampleHistory)).isTrue();
        assertThat(RunnerClaimService.matchesBibOrFiveKmId(" 468 ", sampleHistory)).isTrue();

        assertThat(RunnerClaimService.matchesBibOrFiveKmId("99999", sampleHistory)).isFalse();
        assertThat(RunnerClaimService.matchesBibOrFiveKmId("   ", sampleHistory)).isFalse();
        assertThat(RunnerClaimService.matchesBibOrFiveKmId(null, sampleHistory)).isFalse();
    }

    @Test
    void stravaClaimMatcherMatchesGpsRunOnRaceDateAndDistance() {
        List<StravaActivitySample> gpsMatch = List.of(
                new StravaActivitySample("Run", false, 5040.0, LocalDate.of(2026, 11, 21))
        );
        assertThat(StravaClaimMatcher.matchesRaceHistory(gpsMatch, sampleHistory)).isTrue();

        // TrailRun within +/- 12% distance tolerance
        List<StravaActivitySample> trailMatch = List.of(
                new StravaActivitySample("TrailRun", false, 23200.0, LocalDate.of(2026, 10, 4))
        );
        assertThat(StravaClaimMatcher.matchesRaceHistory(trailMatch, sampleHistory)).isTrue();
    }

    @Test
    void stravaClaimMatcherRejectsManualEntriesCyclingAndWrongDateOrDistance() {
        // Anti-cheat: manual entry must NEVER verify a claim
        assertThat(StravaClaimMatcher.matchesRaceHistory(
                List.of(new StravaActivitySample("Run", true, 5000.0, LocalDate.of(2026, 11, 21))),
                sampleHistory
        )).isFalse();

        // Cycling activity must not verify a running race
        assertThat(StravaClaimMatcher.matchesRaceHistory(
                List.of(new StravaActivitySample("Ride", false, 5000.0, LocalDate.of(2026, 11, 21))),
                sampleHistory
        )).isFalse();

        // Wrong date
        assertThat(StravaClaimMatcher.matchesRaceHistory(
                List.of(new StravaActivitySample("Run", false, 5000.0, LocalDate.of(2026, 11, 10))),
                sampleHistory
        )).isFalse();

        // Wrong distance on same day
        assertThat(StravaClaimMatcher.matchesRaceHistory(
                List.of(new StravaActivitySample("Run", false, 15000.0, LocalDate.of(2026, 11, 21))),
                sampleHistory
        )).isFalse();
    }

    @Test
    void stravaClaimMatcherHandlesCyrillicLatinNameFallback() {
        assertThat(StravaClaimMatcher.matchesAthleteName("Ivan", "Petrov", "ivan petrov")).isTrue();
        assertThat(StravaClaimMatcher.matchesAthleteName("Иван", "Петров", "ivan petrov")).isTrue();
        assertThat(StravaClaimMatcher.matchesAthleteName("Georgi", "Dimitrov", "ivan petrov")).isFalse();
    }

    @Test
    void signedStravaStateRoundTripsAndRejectsTampering() {
        JwtTokenService jwt = new JwtTokenService(
                new ObjectMapper(),
                "unit-test-secret-key-with-plenty-of-length-32plus",
                24
        );
        UUID userId = UUID.randomUUID();

        String state = jwt.issueStravaState("claim", "ivan-petrov", userId);
        JwtTokenService.StravaOAuthState verified = jwt.verifyStravaState(state);

        assertThat(verified.mode()).isEqualTo("claim");
        assertThat(verified.runnerSlug()).isEqualTo("ivan-petrov");
        assertThat(verified.userId()).isEqualTo(userId);

        assertThatThrownBy(() -> jwt.verifyStravaState(state + "tamper"))
                .isInstanceOf(UnauthorizedException.class);
    }
}
