package bg.runscore.domain;

import bg.runscore.domain.discovery.DiscoveredRace;
import bg.runscore.domain.discovery.TracksportCalendarDiscoverySource;
import bg.runscore.domain.discovery.TrailSeriesDiscoverySource;
import bg.runscore.domain.importer.ParsedResultRow;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceStatus;
import bg.runscore.domain.model.RaceSurface;
import bg.runscore.domain.sync.TracksportLiveFeedProvider;
import bg.runscore.domain.sync.TrailSeriesFeedProvider;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MultiPlatformProvidersTest {

    @Test
    void parsesTracksportLiveCompetitorRows() {
        TracksportLiveFeedProvider provider = new TracksportLiveFeedProvider();
        String sampleHtml = """
                <div class="results-tbody">
                  <div class="results-tr fin has-finished pointer" itemprop="competitor" itemscope itemtype="https://schema.org/Person">
                    <div class="results-td text-center"><strong><span itemprop="value">1</span></strong></div>
                    <div class="results-td text-center"><span itemprop="additionalProperty"><meta itemprop="name" content="BibNumber"><span itemprop="value">468</span></span></div>
                    <div class="results-td name"><strong itemprop="name">Кольо Райчинов</strong></div>
                    <div class="results-td">Rose valley marathon</div>
                    <div class="results-td">Мъже</div>
                    <div class="results-td">Финал (24 km)</div>
                    <div class="results-td"><span itemprop="additionalProperty"><meta itemprop="name" content="OfficialTime"><b itemprop="value">01:40:26</b></span></div>
                  </div>
                  <div class="results-tr fin has-finished pointer" itemprop="competitor" itemscope itemtype="https://schema.org/Person">
                    <div class="results-td text-center"><strong><span itemprop="value">2</span></strong></div>
                    <div class="results-td text-center"><span itemprop="additionalProperty"><meta itemprop="name" content="BibNumber"><span itemprop="value">112</span></span></div>
                    <div class="results-td name"><strong itemprop="name">Мария Георгиева</strong></div>
                    <div class="results-td">Begach</div>
                    <div class="results-td">Жени</div>
                    <div class="results-td">Финал (24 km)</div>
                    <div class="results-td"><span itemprop="additionalProperty"><meta itemprop="name" content="OfficialTime"><b itemprop="value">01:55:10</b></span></div>
                  </div>
                  <div class="results-tr dnf has-finished pointer" itemprop="competitor" itemscope itemtype="https://schema.org/Person">
                    <div class="results-td text-center"><strong><span itemprop="value">DNF</span></strong></div>
                    <div class="results-td text-center"><span itemprop="additionalProperty"><meta itemprop="name" content="BibNumber"><span itemprop="value">999</span></span></div>
                    <div class="results-td name"><strong itemprop="name">Петър Незавършил</strong></div>
                    <div class="results-td">Test Club</div>
                    <div class="results-td">Мъже</div>
                    <div class="results-td">CP2 (12 km)</div>
                    <div class="results-td"><span itemprop="additionalProperty"><meta itemprop="name" content="OfficialTime"><b itemprop="value">00:52:00</b></span></div>
                  </div>
                </div>
                """;

        List<ParsedResultRow> rows = provider.parseRouteHtml(sampleHtml);

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).fullName()).isEqualTo("Кольо Райчинов");
        assertThat(rows.get(0).bibNumber()).isEqualTo("468");
        assertThat(rows.get(0).club()).isEqualTo("Rose valley marathon");
        assertThat(rows.get(0).gender()).isEqualTo(Gender.M);
        assertThat(rows.get(0).finishTime().formatClock()).isEqualTo("01:40:26");

        assertThat(rows.get(1).fullName()).isEqualTo("Мария Георгиева");
        assertThat(rows.get(1).gender()).isEqualTo(Gender.F);
        assertThat(rows.get(1).club()).isEqualTo("Begach");
    }

    @Test
    void parsesTrailSeriesResultsAndFiltersByDistance() {
        TrailSeriesFeedProvider provider = new TrailSeriesFeedProvider();
        String sampleHtml = """
                <table>
                  <tr><th colspan="4">21KM МЪЖЕ</th><th>First name</th><th>Last name</th><th>Team</th><th>Number</th><th>Finish</th></tr>
                  <tr><td>1</td><td>Veselin</td><td>Velinov &#8211; Benzino</td><td></td><td>191</td><td>1:42:01</td></tr>
                  <tr><th colspan="4">21КМ ЖЕНИ</th><th>First name</th><th>Last name</th><th>Team</th><th>Number</th><th>Finish</th></tr>
                  <tr><td>1</td><td>Elena</td><td>Nikolova</td><td>ICDSOFT</td><td>159</td><td>1:58:22</td></tr>
                  <tr><th colspan="4">10КМ МЪЖЕ</th><th>First name</th><th>Last name</th><th>Team</th><th>Number</th><th>Finish</th></tr>
                  <tr><td>1</td><td>Georgi</td><td>Petrov</td><td>5kmrun</td><td>45</td><td>00:44:10</td></tr>
                </table>
                """;

        List<ParsedResultRow> halfRows = provider.parseResultsHtml(sampleHtml, new BigDecimal("21"));
        assertThat(halfRows).hasSize(2);
        assertThat(halfRows.get(0).fullName()).isEqualTo("Veselin Velinov - Benzino");
        assertThat(halfRows.get(0).bibNumber()).isEqualTo("191");
        assertThat(halfRows.get(0).gender()).isEqualTo(Gender.M);
        assertThat(halfRows.get(0).finishTime().formatClock()).isEqualTo("01:42:01");
        assertThat(halfRows.get(1).gender()).isEqualTo(Gender.F);
        assertThat(halfRows.get(1).club()).isEqualTo("ICDSOFT");
    }

    @Test
    void tracksportCalendarParsesCompletedDateRangeAndFiltersCyclingOnly() {
        TracksportCalendarDiscoverySource source = new TracksportCalendarDiscoverySource();
        String html = """
                <a href="https://tracksport.live/r/trakiiski-care-maraton-i-2026" class="event-card">
                  <div class="event-card-content">
                    <div class="event-date"><span>03 Oct 2026 - 04 Oct 2026</span></div>
                    <h3 class="event-title">Тракийски царе - Маратон I 2026</h3>
                    <div class="event-organiser"><span>Казанлък</span></div>
                    <div class="event-location"><span>Казанлък</span></div>
                    <div class="event-routes"><span class="route-badge-mini">24 km</span></div>
                  </div>
                </a>
                <a href="https://tracksport.live/r/dierzavno-voenno-piervenstvo-po-funkcionalen-fitnes-2026" class="event-card">
                  <div class="event-card-content">
                    <div class="event-date"><span>03 Oct 2026</span></div>
                    <h3 class="event-title">Държавно първенство по функционален фитнес</h3>
                    <div class="event-organiser"><span>Sofia</span></div>
                    <div class="event-location"><span>Sofia</span></div>
                  </div>
                </a>
                """;

        List<DiscoveredRace> races = source.parseCalendarPage(html);

        assertThat(races).hasSize(1);
        assertThat(races.get(0).name()).isEqualTo("Тракийски царе - Маратон I 2026");
        assertThat(races.get(0).status()).isEqualTo(RaceStatus.COMPLETED);
    }

    @Test
    void trailSeriesDiscoveryExtractsMultiDistanceEventMetadata() {
        TrailSeriesDiscoverySource source = new TrailSeriesDiscoverySource();
        String html = """
                <html>
                  <head>
                    <title>Buhovo Half Marathon&#8217;26 &#8211; Results &#8211; RunBG Trail Series</title>
                    <meta property="article:published_time" content="2026-04-12T18:00:00+03:00" />
                  </head>
                  <body>
                    <table>
                      <tr><th>21KM МЪЖЕ</th><th>First name</th><th>Last name</th></tr>
                      <tr><th>21КМ ЖЕНИ</th><th>First name</th><th>Last name</th></tr>
                      <tr><th>10КМ МЪЖЕ</th><th>First name</th><th>Last name</th></tr>
                    </table>
                  </body>
                </html>
                """;

        DiscoveredRace race = source.parseEventPage("https://trailseries.bg/buhovo-half-marathon26-results/", html);

        assertThat(race).isNotNull();
        assertThat(race.name()).isEqualTo("Buhovo Half Marathon'26");
        assertThat(race.city()).isEqualTo("Sofia");
        assertThat(race.surface()).isEqualTo(RaceSurface.TRAIL);
        assertThat(race.distances()).extracting(DiscoveredRace.DiscoveredDistance::label)
                .containsExactly("21 km", "10 km");
        assertThat(race.distances().get(0).feedProviderKey()).isEqualTo("trailseries-bg");
        assertThat(race.distances().get(0).feedSourceUrl())
                .isEqualTo("https://trailseries.bg/buhovo-half-marathon26-results/#dist=21");
    }

    @Test
    void trailSeriesParsesSummaryDashHeadingsAndSkipsPaceColumn() {
        TrailSeriesDiscoverySource discovery = new TrailSeriesDiscoverySource();
        String html = """
                <html>
                  <head><title>Baba Marta Run'23 &#8211; Results &#8211; RunBG Trail Series</title></head>
                  <body>
                    <details><summary>16КМ - МЪЖЕ 58 финиширали</summary>
                      <table>
                        <tr><th>Място</th><th>Бегач</th><th>№</th><th>Време</th><th>Изоставане</th><th>мин/км</th></tr>
                        <tr><td>1</td><td>Иво Андреев</td><td></td><td>36</td><td>1:15:47</td><td>-</td><td>4:44</td></tr>
                      </table>
                    </details>
                    <details><summary>10КМ - МЪЖЕ 23 финиширали</summary>
                      <table>
                        <tr><th>Място</th><th>Бегач</th><th>№</th><th>Време</th><th>Изоставане</th><th>мин/км</th></tr>
                        <tr><td>1</td><td>Danail Velinov</td><td>Tri Team - Sofia</td><td>145</td><td>0:44:20</td><td>-</td><td>4:26</td></tr>
                      </table>
                    </details>
                  </body>
                </html>
                """;
        DiscoveredRace race = discovery.parseEventPage("https://trailseries.bg/baba-marta-run23-results/", html);
        assertThat(race.distances()).extracting(DiscoveredRace.DiscoveredDistance::label)
                .containsExactly("16 km", "10 km");

        TrailSeriesFeedProvider feed = new TrailSeriesFeedProvider();
        List<ParsedResultRow> rows10k = feed.parseResultsHtml(html, new BigDecimal("10"));
        assertThat(rows10k).hasSize(1);
        assertThat(rows10k.get(0).fullName()).isEqualTo("Danail Velinov");
        assertThat(rows10k.get(0).finishTime().formatClock()).isEqualTo("00:44:20");
    }

    @Test
    void tracksportAndRaceTrackingRejectDsqRankCellsAndTimingServiceReconciles() {
        TracksportLiveFeedProvider tracksport = new TracksportLiveFeedProvider();
        String tsHtml = """
                <div class="results-tbody">
                  <div class="results-tr fin has-finished pointer" itemprop="competitor">
                    <div class="results-td"><strong>1</strong></div>
                    <div class="results-td"><meta itemprop="name" content="BibNumber"><span itemprop="value">101</span></div>
                    <div class="results-td name"><strong itemprop="name">Петър Делков</strong></div>
                    <div class="results-td">Club</div>
                    <div class="results-td">Мъже</div>
                    <div class="results-td"><meta itemprop="name" content="OfficialTime"><b itemprop="value">01:25:09</b></div>
                  </div>
                  <div class="results-tr fin has-finished pointer" itemprop="competitor">
                    <div class="results-td"><strong>DSQ</strong></div>
                    <div class="results-td"><meta itemprop="name" content="BibNumber"><span itemprop="value">5086</span></div>
                    <div class="results-td name"><strong itemprop="name">Дисквалифициран Бегач</strong></div>
                    <div class="results-td">Club</div>
                    <div class="results-td">Мъже</div>
                    <div class="results-td"><meta itemprop="name" content="OfficialTime"><b itemprop="value">01:00:09</b></div>
                  </div>
                </div>
                """;
        List<ParsedResultRow> tsRows = tracksport.parseRouteHtml(tsHtml);
        assertThat(tsRows).hasSize(1);
        assertThat(tsRows.get(0).fullName()).isEqualTo("Петър Делков");

        bg.runscore.domain.sync.RaceTrackingFeedProvider rt = new bg.runscore.domain.sync.RaceTrackingFeedProvider();
        String rtHtml = """
                <table>
                  <tr class=t4><td>1</td><td>101<div class=t000>BUL</div></td><td>Kristiyan<br>Ivanov</td><td>M<br>1</td><td></td><td><B>02:10:35</B><div class=t0>@ Final</div></td></tr>
                  <tr class=t4><td>DSQ</td><td>102<div class=t000>BUL</div></td><td>Disqualified<br>Runner</td><td>M<br>0</td><td></td><td><B>01:10:00</B><div class=t0>@ Final</div></td></tr>
                </table>
                """;
        List<ParsedResultRow> rtRows = rt.parseResultsHtml(rtHtml);
        assertThat(rtRows).hasSize(1);
        assertThat(rtRows.get(0).fullName()).isEqualTo("Kristiyan Ivanov");
        assertThat(rtRows.get(0).nationality()).isEqualTo("BUL");

        // Verify TimingService.importParsedRows(..., replaceExisting=true) prunes stale runners
        var raceRepo = org.mockito.Mockito.mock(bg.runscore.repository.RaceRepository.class);
        var runnerRepo = org.mockito.Mockito.mock(bg.runscore.repository.RunnerRepository.class);
        var resultRepo = org.mockito.Mockito.mock(bg.runscore.repository.ResultRepository.class);
        java.util.UUID distId = java.util.UUID.randomUUID();
        java.util.UUID raceId = java.util.UUID.randomUUID();
        java.util.UUID validRunnerId = java.util.UUID.randomUUID();

        var dist = new bg.runscore.domain.model.RaceDistance(
                distId, raceId, "5 km", new BigDecimal("5.00"), 30, java.time.OffsetDateTime.now()
        );
        var runner = new bg.runscore.domain.model.Runner(
                validRunnerId, "militsa-mircheva", "Militsa Mircheva", "militsa mircheva",
                Gender.F, 1994, null, "Atlet", null, false, null, null, null, null
        );
        org.mockito.Mockito.when(raceRepo.findDistanceById(distId)).thenReturn(java.util.Optional.of(dist));
        org.mockito.Mockito.when(runnerRepo.findBestMatch("militsa mircheva", Gender.F, 1994))
                .thenReturn(java.util.Optional.of(runner));
        org.mockito.Mockito.when(resultRepo.countResultsByDistance(distId)).thenReturn(2);
        org.mockito.Mockito.when(resultRepo.deleteResultsNotInRunnerSet(
                org.mockito.ArgumentMatchers.eq(distId),
                org.mockito.ArgumentMatchers.argThat(s -> s.size() == 1 && s.contains(validRunnerId))
        )).thenReturn(1);

        var timingService = new bg.runscore.service.TimingService(raceRepo, runnerRepo, resultRepo, List.of());
        timingService.importParsedRows(
                "sofia-2026",
                distId,
                List.of(new ParsedResultRow("10964", "Militsa Mircheva", Gender.F, 1994, "Atlet", "5K",
                        bg.runscore.domain.model.ResultStatus.FINISHED, bg.runscore.domain.model.RaceTime.parse("00:17:01"))),
                true
        );
        org.mockito.Mockito.verify(resultRepo).deleteResultsNotInRunnerSet(
                org.mockito.ArgumentMatchers.eq(distId),
                org.mockito.ArgumentMatchers.argThat(s -> s.size() == 1 && s.contains(validRunnerId))
        );
        org.mockito.Mockito.verify(resultRepo).upsertResult(
                distId, validRunnerId, "10964", bg.runscore.domain.model.ResultStatus.FINISHED,
                17 * 60_000L + 1_000L, "5K", null, null
        );
    }
}
