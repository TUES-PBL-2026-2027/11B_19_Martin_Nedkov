package bg.runscore.domain;

import bg.runscore.domain.discovery.DiscoveredRace;
import bg.runscore.domain.discovery.RaceTrackingDiscoverySource;
import bg.runscore.domain.discovery.TracksportCalendarDiscoverySource;
import bg.runscore.domain.importer.ParsedResultRow;
import bg.runscore.domain.importer.ResultSanityValidator;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceDistance;
import bg.runscore.domain.model.RaceStatus;
import bg.runscore.domain.model.RaceSurface;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.ResultStatus;
import bg.runscore.domain.sync.RaceTrackingFeedProvider;
import bg.runscore.domain.sync.TracksportLiveFeedProvider;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TimedUltraModeTest {

    @Test
    void allowsTimedAndBackyardRunningEventsWhileStillBlockingRelaysAndCycling() {
        assertThat(ResultSanityValidator.isNonRunningRoute("Danube 24h Run 2026")).isFalse();
        assertThat(ResultSanityValidator.isNonRunningRoute("Wolf Backyard Ultra 2025")).isFalse();
        assertThat(ResultSanityValidator.isNonRunningRoute("СТЕНАТА RUN 2026")).isFalse();
        assertThat(ResultSanityValidator.isNonRunningRoute("6h Run")).isFalse();

        assertThat(ResultSanityValidator.isNonRunningRoute("3*2h Relay")).isTrue();
        assertThat(ResultSanityValidator.isNonRunningRoute("Business Run Sofia 2026")).isTrue();
        assertThat(ResultSanityValidator.isNonRunningRoute("Gran Fondo 2026")).isTrue();

        assertThat(ResultSanityValidator.isTimedOrBackyardRace("Danube 24h Run 2026")).isTrue();
        assertThat(ResultSanityValidator.isTimedOrBackyardRace("Wolf Backyard Ultra 2025")).isTrue();
        assertThat(ResultSanityValidator.isTimedOrBackyardRace("12h Run")).isTrue();
        assertThat(ResultSanityValidator.isTimedOrBackyardRace("Sofia Marathon 2026")).isFalse();

        // 205.2 km in 24:31:06 (~7:10 /km) is valid; 205.2 km in 6h (1:45 /km cycling) is rejected
        assertThat(ResultSanityValidator.isPlausibleDistanceAchieved(
                new BigDecimal("205.200"), RaceTime.parse("24:31:06")
        )).isTrue();
        assertThat(ResultSanityValidator.isPlausibleDistanceAchieved(
                new BigDecimal("205.200"), RaceTime.parse("06:00:00")
        )).isFalse();
        assertThat(ResultSanityValidator.isPlausibleDistanceAchieved(
                null, RaceTime.parse("24:00:00")
        )).isFalse();
    }

    @Test
    void tracksportDiscoveryAndFeedParseDanube24hTimedRoutesAndDistances() {
        TracksportCalendarDiscoverySource discovery = new TracksportCalendarDiscoverySource();
        DiscoveredRace baseRace = new DiscoveredRace(
                "ts-danube-24h-run-2026",
                "Danube 24h Run 2026",
                "Русе",
                "Русе",
                OffsetDateTime.parse("2026-03-28T09:00:00+02:00"),
                RaceSurface.ROAD,
                RaceStatus.COMPLETED,
                "СЛАК Дунав",
                "https://tracksport.live/r/danube-24h-run-2026",
                "https://tracksport.live/r/danube-24h-run-2026",
                "https://tracksport.live/r/danube-24h-run-2026",
                List.of()
        );

        String routesHtml = """
                <div class="routes">
                  <a href="https://tracksport.live/r/danube-24h-run-2026/route/24h-run-4">24h Run</a>
                  <a href="https://tracksport.live/r/danube-24h-run-2026/route/12h-run-3">12h Run</a>
                  <a href="https://tracksport.live/r/danube-24h-run-2026/route/6h-run-3">6h Run</a>
                  <a href="https://tracksport.live/r/danube-24h-run-2026/route/32h-relay-3">3*2h Relay</a>
                </div>
                """;

        List<DiscoveredRace.DiscoveredDistance> distances = discovery.parseResultRoutesHtml(baseRace, routesHtml);
        assertThat(distances).hasSize(3);
        assertThat(distances).extracting(DiscoveredRace.DiscoveredDistance::label)
                .containsExactly("24h Run", "12h Run", "6h Run");
        assertThat(distances).allMatch(d -> RaceDistance.RANKING_DISTANCE.equals(d.rankingMode()));
        assertThat(distances.get(0).durationMinutes()).isEqualTo(1440);
        assertThat(distances.get(1).durationMinutes()).isEqualTo(720);
        assertThat(distances.get(2).durationMinutes()).isEqualTo(360);

        TracksportLiveFeedProvider feed = new TracksportLiveFeedProvider();
        String resultsHtml = """
                <div class="results-tbody">
                  <div class="results-tr fin has-finished pointer" itemprop="competitor" itemscope itemtype="https://schema.org/Person">
                    <div class="results-td text-center"><strong><span itemprop="value">1</span></strong></div>
                    <div class="results-td text-center"><span itemprop="additionalProperty"><meta itemprop="name" content="BibNumber"><span itemprop="value">201</span></span></div>
                    <div class="results-td name"><strong itemprop="name">Gergana Malcheva</strong></div>
                    <div class="results-td">Баси Кефа</div>
                    <div class="results-td">Women</div>
                    <div class="results-td"><strong>513</strong></div>
                    <div class="results-td">-</div>
                    <div class="results-td"><strong>205.200</strong></div>
                    <div class="results-td"><span itemprop="additionalProperty"><meta itemprop="name" content="OfficialTime"><b itemprop="value">24:31:06</b></span></div>
                  </div>
                </div>
                """;

        List<ParsedResultRow> rows = feed.parseRouteHtml(resultsHtml);
        assertThat(rows).hasSize(1);
        ParsedResultRow winner = rows.get(0);
        assertThat(winner.fullName()).isEqualTo("Gergana Malcheva");
        assertThat(winner.gender()).isEqualTo(Gender.F);
        assertThat(winner.club()).isEqualTo("Баси Кефа");
        assertThat(winner.lapsCompleted()).isEqualTo(513);
        assertThat(winner.distanceAchievedKm()).isEqualByComparingTo(new BigDecimal("205.200"));
        assertThat(winner.finishTime().formatClock()).isEqualTo("24:31:06");
    }

    @Test
    void raceTrackingDiscoveryAndFeedParseWolfBackyardUltraLapsAndLastManStanding() {
        RaceTrackingDiscoverySource discovery = new RaceTrackingDiscoverySource();
        String overviewHtml = """
                <table>
                  <tr>
                    <td><a href="race.php?race_id=1">Wolf Backyard Ultra 2025 | Last Man Standing</a></td>
                    <td>Laps 6.8km / 210m D+ | Finished: 1</td>
                  </tr>
                </table>
                """;

        DiscoveredRace race = discovery.parseEventOverview("wolf2025/", "Wolf Backyard Ultra 2025", 2025, overviewHtml);
        assertThat(race).isNotNull();
        assertThat(race.distances()).hasSize(1);
        DiscoveredRace.DiscoveredDistance dist = race.distances().get(0);
        assertThat(dist.label()).isEqualTo("Backyard Ultra");
        assertThat(dist.rankingMode()).isEqualTo(RaceDistance.RANKING_DISTANCE);
        assertThat(dist.distanceKm()).isEqualByComparingTo(new BigDecimal("6.8"));
        assertThat(dist.feedSourceUrl()).endsWith("results.php?race_id=1#mode=backyard&lapKm=6.8");

        RaceTrackingFeedProvider feed = new RaceTrackingFeedProvider();
        String backyardResultsHtml = """
                <table>
                  <tr class=t4>
                    <td>1</td>
                    <td>101<br><div class=t000>BUL</div></td>
                    <td>Николай<br>Христов</td>
                    <td>M<br>1</td>
                    <td>M</td>
                    <td><B>23:24:45</B><div class=t1>0 km</div><div class=t0>@ Check24</div></td>
                  </tr>
                  <tr class=t4>
                    <td>DNF</td>
                    <td>102<br><div class=t000>BUL</div></td>
                    <td>Йосиф<br>Банков</td>
                    <td>M<br>2</td>
                    <td>M</td>
                    <td><B>23:24:43</B><div class=t1>0 km</div><div class=t0>@ Check24</div></td>
                  </tr>
                  <tr class=t4>
                    <td>DNF</td>
                    <td>103<br><div class=t000>BUL</div></td>
                    <td>Кирил<br>Рангелов</td>
                    <td>M<br>3</td>
                    <td>M</td>
                    <td><B>18:27:26</B><div class=t1>0 km</div><div class=t0>@ Check19</div></td>
                  </tr>
                </table>
                """;

        List<ParsedResultRow> rows = feed.parseResultsHtml(backyardResultsHtml, true, new BigDecimal("6.8"));
        assertThat(rows).hasSize(3);

        assertThat(rows.get(0).fullName()).isEqualTo("Николай Христов");
        assertThat(rows.get(0).status()).isEqualTo(ResultStatus.FINISHED);
        assertThat(rows.get(0).lapsCompleted()).isEqualTo(24);
        assertThat(rows.get(0).distanceAchievedKm()).isEqualByComparingTo(new BigDecimal("163.20"));

        assertThat(rows.get(1).fullName()).isEqualTo("Йосиф Банков");
        assertThat(rows.get(1).status()).isEqualTo(ResultStatus.DNF);
        assertThat(rows.get(1).lapsCompleted()).isEqualTo(24);
        assertThat(rows.get(1).distanceAchievedKm()).isEqualByComparingTo(new BigDecimal("163.20"));

        assertThat(rows.get(2).fullName()).isEqualTo("Кирил Рангелов");
        assertThat(rows.get(2).lapsCompleted()).isEqualTo(19);
        assertThat(rows.get(2).distanceAchievedKm()).isEqualByComparingTo(new BigDecimal("129.20"));
    }
}
