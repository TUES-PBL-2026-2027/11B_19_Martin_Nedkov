package bg.runscore.domain;

import bg.runscore.domain.discovery.DiscoveredRace;
import bg.runscore.domain.discovery.KalendarByaganeDiscoverySource;
import bg.runscore.domain.discovery.RaceTimingBgDiscoverySource;
import bg.runscore.domain.discovery.RaceTrackingDiscoverySource;
import bg.runscore.domain.discovery.TracksportCalendarDiscoverySource;
import bg.runscore.domain.importer.ParsedResultRow;
import bg.runscore.domain.importer.ResultSanityValidator;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceStatus;
import bg.runscore.domain.model.RaceSurface;
import bg.runscore.domain.sync.RaceResultFeedProvider;
import bg.runscore.domain.sync.RaceTrackingFeedProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class BulgarianSourcesDiscoveryTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void kalendarByaganeParsesUpcomingBulgarianRacesAndFiltersNonRunning() {
        KalendarByaganeDiscoverySource source = new KalendarByaganeDiscoverySource();
        String sampleHtml = """
                <div id="race-cards-container">
                  <a href="/stranitsi-na-sastezaniyata/polumaraton_nesebar/" class="race-card"
                     data-name="ПОЛУМАРАТОН НЕСЕБЪР" data-date="20270418" data-county="Бургас"
                     data-race-type="Шосейно" data-distance="21.1 km, 10 km" data-location="Несебър"></a>
                  <a href="/stranitsi-na-sastezaniyata/natsionalen_kros/" class="race-card"
                     data-name="Национален крос &quot;По стъпките на Васил Левски&quot;" data-date="20270315"
                     data-county="Пловдив" data-race-type="Крос" data-distance="8 km" data-location="Карлово"></a>
                  <a href="/stranitsi-na-sastezaniyata/mtb_cup/" class="race-card"
                     data-name="Велообиколка MTB 2027" data-date="20270510"
                     data-county="София" data-race-type="Колоездене" data-distance="50 km" data-location="София"></a>
                </div>
                """;

        List<DiscoveredRace> races = source.parseCalendarHtml(sampleHtml);

        assertThat(races).hasSize(2);
        assertThat(races.get(0).name()).isEqualTo("ПОЛУМАРАТОН НЕСЕБЪР 2027");
        assertThat(races.get(0).city()).isEqualTo("Burgas");
        assertThat(races.get(0).surface()).isEqualTo(RaceSurface.ROAD);
        assertThat(races.get(0).status()).isEqualTo(RaceStatus.UPCOMING);
        assertThat(races.get(0).distances()).hasSize(2);

        assertThat(races.get(1).surface()).isEqualTo(RaceSurface.CROSS_COUNTRY);
        assertThat(races.get(1).city()).isEqualTo("Plovdiv");
    }

    @Test
    void raceTimingBgDetectsCrossCountrySurfaceAndFiltersDuathlon() {
        RaceTimingBgDiscoverySource source = new RaceTimingBgDiscoverySource(objectMapper);
        String xcHtml = """
                <html><head><title>Национален шампионат по кроскънтри - 24.10.2026 - Времеизмерване | Race Timing BG</title></head>
                <body><script>let rrp=new RRPublish(document.getElementById("divRRPublish"), 999999, "results");</script></body></html>
                """;
        String duathlonHtml = """
                <html><head><title>ДП Дуатлон Русе - 03.10.2026 - Времеизмерване | Race Timing BG</title></head>
                <body></body></html>
                """;

        DiscoveredRace xc = source.parseEventPage("https://racetimingbg.com/event/xc-24-10-2026/", xcHtml, false);
        DiscoveredRace duathlon = source.parseEventPage("https://racetimingbg.com/event/duatlon-03-10-2026/", duathlonHtml, false);

        assertThat(xc).isNotNull();
        assertThat(xc.surface()).isEqualTo(RaceSurface.CROSS_COUNTRY);
        assertThat(xc.status()).isEqualTo(RaceStatus.COMPLETED);
        assertThat(duathlon).isNull();
    }

    @Test
    void raceResultParsesRealNestedMorningRunSofiaFormat() throws Exception {
        RaceResultFeedProvider provider = new RaceResultFeedProvider(objectMapper);
        String liveLikeJson = """
                {
                  "DataFields": ["BIB","ID","Start([GenderRank.P])","DisplayName","SEX","CLUB","Start([AG_Rank_Name])","Start([{LastSplit}.GUN])","Started([{LastSplit}])","Start(if([FINISHED];[Finish.AUTORANK.GapTop];[{LastSplit}.GENDER.GapTop]))"],
                  "data": {
                    "#1_5 km": {
                      "#1_Female": [
                        ["5113","10","1.","Юлия ВАСИЛЕВА","f","","","21:35","21:34","--"],
                        ["5209","360","3.","Aksiniya PETKOVA","f","EPAM","","24:43","24:39","+3:05"]
                      ]
                    }
                  }
                }
                """;

        List<ParsedResultRow> rows = provider.parseResultListJson(liveLikeJson);

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).bibNumber()).isEqualTo("5113");
        assertThat(rows.get(0).fullName()).isEqualTo("Юлия ВАСИЛЕВА");
        assertThat(rows.get(0).gender()).isEqualTo(Gender.F);
        assertThat(rows.get(0).finishTime().formatClock()).isEqualTo("00:21:34");
        assertThat(rows.get(1).club()).isEqualTo("EPAM");
        assertThat(rows.get(1).finishTime().formatClock()).isEqualTo("00:24:39");
    }

    @Test
    void raceResultParsesSofiaMarathon2025TenKmWithoutPickingNationCodeAsName() throws Exception {
        RaceResultFeedProvider provider = new RaceResultFeedProvider(objectMapper);
        String sofia10kJson = """
                {
                  "DataFields": ["BIB","ID","WithStatus([GenderRank.p])","FLNAME","NATION.IOCNAME","YEAR","CLUB","Finish.GUN","Finish.CHIP"],
                  "data": {
                    "#1_10K": {
                      "#1_Female": [
                        ["6361","8079","1.","Девора Аврамова","BUL","2000","ASICS","33:52","33:51"]
                      ],
                      "#2_Male": [
                        ["4102","5120","12.","Иван Петров","BUL","2004","Begach","36:14","36:10"]
                      ]
                    }
                  }
                }
                """;

        List<ParsedResultRow> rows = provider.parseResultListJson(sofia10kJson);

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).fullName()).isEqualTo("Девора Аврамова");
        assertThat(rows.get(0).gender()).isEqualTo(Gender.F);
        assertThat(rows.get(0).birthYear()).isEqualTo(2000);
        assertThat(rows.get(0).club()).isEqualTo("ASICS");
        assertThat(rows.get(0).finishTime().formatClock()).isEqualTo("00:33:51");

        assertThat(rows.get(1).fullName()).isEqualTo("Иван Петров");
        assertThat(rows.get(1).gender()).isEqualTo(Gender.M);
        assertThat(rows.get(1).birthYear()).isEqualTo(2004);
        assertThat(rows.get(1).finishTime().formatClock()).isEqualTo("00:36:10");
    }

    @Test
    void balkanCrossCountryDiscoversAllFourDistancesAndIsolatesContestsStrictly() throws Exception {
        RaceTimingBgDiscoverySource rtbg = new RaceTimingBgDiscoverySource(objectMapper);
        String balkanConfig = """
                {
                  "contests": {
                    "1": "Junior Women",
                    "2": "Junior Men",
                    "3": "Women U23",
                    "4": "Men U23",
                    "5": "Women",
                    "6": "Men"
                  },
                  "splits": [
                    {"Contest": 1, "Name": "Lap1"}, {"Contest": 1, "Name": "Lap2"}, {"Contest": 1, "Name": "Lap3"}, {"Contest": 1, "Name": "Finish"},
                    {"Contest": 2, "Name": "Lap1"}, {"Contest": 2, "Name": "Lap2"}, {"Contest": 2, "Name": "Lap3"}, {"Contest": 2, "Name": "Lap4"}, {"Contest": 2, "Name": "Lap5"}, {"Contest": 2, "Name": "Finish"},
                    {"Contest": 3, "Name": "Lap1"}, {"Contest": 3, "Name": "Lap2"}, {"Contest": 3, "Name": "Lap3"}, {"Contest": 3, "Name": "Lap4"}, {"Contest": 3, "Name": "Lap5"}, {"Contest": 3, "Name": "Finish"},
                    {"Contest": 4, "Name": "Lap1"}, {"Contest": 4, "Name": "Lap2"}, {"Contest": 4, "Name": "Lap3"}, {"Contest": 4, "Name": "Lap4"}, {"Contest": 4, "Name": "Lap5"}, {"Contest": 4, "Name": "Lap6"}, {"Contest": 4, "Name": "Lap7"}, {"Contest": 4, "Name": "Finish"},
                    {"Contest": 5, "Name": "Lap1"}, {"Contest": 5, "Name": "Lap2"}, {"Contest": 5, "Name": "Lap3"}, {"Contest": 5, "Name": "Lap4"}, {"Contest": 5, "Name": "Lap5"}, {"Contest": 5, "Name": "Lap6"}, {"Contest": 5, "Name": "Lap7"}, {"Contest": 5, "Name": "Finish"},
                    {"Contest": 6, "Name": "Lap1"}, {"Contest": 6, "Name": "Lap2"}, {"Contest": 6, "Name": "Lap3"}, {"Contest": 6, "Name": "Lap4"}, {"Contest": 6, "Name": "Lap5"}, {"Contest": 6, "Name": "Lap6"}, {"Contest": 6, "Name": "Lap7"}, {"Contest": 6, "Name": "Lap8"}, {"Contest": 6, "Name": "Lap9"}, {"Contest": 6, "Name": "Finish"}
                  ]
                }
                """;

        List<DiscoveredRace.DiscoveredDistance> distances = rtbg.parseRaceResultContests(
                "433827", "Balkan Cross Country Championships", RaceSurface.CROSS_COUNTRY, balkanConfig
        );

        assertThat(distances).extracting(DiscoveredRace.DiscoveredDistance::label)
                .containsExactly("4 km", "6 km", "8 km", "10 km");
        assertThat(distances.get(0).feedSourceUrl()).endsWith("#contest=1");
        assertThat(distances.get(1).feedSourceUrl()).endsWith("#contest=2,3");
        assertThat(distances.get(2).feedSourceUrl()).endsWith("#contest=4,5");
        assertThat(distances.get(3).feedSourceUrl()).endsWith("#contest=6");

        String combinedListJson = """
                {
                  "DataFields": ["BIB","ID","Photofinish([GenderRank.P])","DisplayName","COUNTRY.FLAG","COUNTRY.IOCNAME","Photofinish({LastSplit}.Gun)","Start(Gap)"],
                  "data": {
                    "#1_Junior Women": {
                      "#1_Finished": [
                        ["113","510","1.","Elif Naz KOSEOGLU","[img]","TUR","14:44","--"]
                      ]
                    },
                    "#5_Women": {
                      "#6_Finished": [
                        ["134","531","1.","Ivanna CHERESHNYOVSKA","[img]","UKR","29:49","--"],
                        ["6","403","2.","Devora AVRAMOVA","[img]","BUL","30:11","+22"]
                      ],
                      "#7_DNS": [
                        ["67","464","","Mihaela BOTNARI","[img]","MDA","",""]
                      ]
                    },
                    "#6_Men": {
                      "#8_Finished": [
                        ["7","404","1.","Ivo BALABANOV","[img]","BUL","33:05","--"],
                        ["129","526","2.","Omer AMACTAN","[img]","TUR","33:16","+11"]
                      ]
                    }
                  }
                }
                """;

        Map<String, String> contestNames = Map.of(
                "1", "Junior Women",
                "2", "Junior Men",
                "3", "Women U23",
                "4", "Men U23",
                "5", "Women",
                "6", "Men"
        );
        RaceResultFeedProvider provider = new RaceResultFeedProvider(objectMapper);

        List<ParsedResultRow> men10k = provider.parseResultListJson(combinedListJson, Set.of("6"), contestNames);
        assertThat(men10k).hasSize(2);
        assertThat(men10k.get(0).fullName()).isEqualTo("Ivo BALABANOV");
        assertThat(men10k.get(0).gender()).isEqualTo(Gender.M);
        assertThat(men10k.get(0).category()).isEqualTo("Men");
        assertThat(men10k.get(0).finishTime().formatClock()).isEqualTo("00:33:05");

        List<ParsedResultRow> women8k = provider.parseResultListJson(combinedListJson, Set.of("4", "5"), contestNames);
        assertThat(women8k).hasSize(2);
        assertThat(women8k.get(0).fullName()).isEqualTo("Ivanna CHERESHNYOVSKA");
        assertThat(women8k.get(0).gender()).isEqualTo(Gender.F);
        assertThat(women8k.get(0).category()).isEqualTo("Women");
    }

    @Test
    void raceTrackingDiscoversPirinUltraAndParsesOfficialFinishers() {
        RaceTrackingDiscoverySource discovery = new RaceTrackingDiscoverySource();
        String indexHtml = """
                <a href="PirinUltra2026/">Pirin Ultra 2026</a>
                <a href="nesebartri2026/">NesebarTri 2026</a>
                <a href="durmitor2024/">Durmitor SkyRace 2024</a>
                <a href="TryavnaUltra2025/">Tryavna Ultra 2025</a>
                """;
        var stubs = discovery.parseIndexHtml(indexHtml, 2024, 10);
        assertThat(stubs).extracting(RaceTrackingDiscoverySource.EventStub::folder)
                .containsExactly("PirinUltra2026/", "TryavnaUltra2025/");

        String overviewHtml = """
                <table>
                <tr><td><a href="race.php?race_id=520">Pirin Ultra 160</a> 160km / 11000D+ Finished: 32 Race Finished</td></tr>
                <tr><td><a href="race.php?race_id=523">Pirin Trail 25</a> 25km / 1000D+ Finished: 447 Race Finished</td></tr>
                </table>
                """;
        DiscoveredRace race = discovery.parseEventOverview("PirinUltra2026/", "Pirin Ultra 2026", 2026, overviewHtml);
        assertThat(race).isNotNull();
        assertThat(race.city()).isEqualTo("Bansko");
        assertThat(race.surface()).isEqualTo(RaceSurface.TRAIL);
        assertThat(race.distances()).hasSize(2);
        assertThat(race.distances().get(0).elevationGainM()).isEqualTo(11000);
        assertThat(race.distances().get(1).feedSourceUrl()).endsWith("PirinUltra2026/results.php?race_id=523");

        RaceTrackingFeedProvider feed = new RaceTrackingFeedProvider();
        String resultsHtml = """
                <table>
                <tr class=t4 bgcolor="#e6ffe6"><td>1</td><td>2242<br><div class=t000>BUL</div></td><td class=t5>Kristiyan<br>Ivanov</td><td>M<br>1</td><td></td><td><B>02:10:35</B><div class=t1>24.9 km</div><div class=t0>@ Final</div></td><td>-</td></tr>
                <tr class=t4 bgcolor="#e6ffe6"><td>2</td><td>2059<br><div class=t000>BUL</div></td><td class=t5>Elena<br>Petrova</td><td>F<br>1</td><td></td><td><B>02:41:12</B><div class=t1>24.9 km</div><div class=t0>@ Final</div></td><td>+ 30:37</td></tr>
                <tr class=t4><td>-</td><td>2099<br></td><td class=t5>Georgi<br>DNF</td><td>M<br>-</td><td></td><td><B>01:12:00</B><div class=t0>DNF</div></td><td>-</td></tr>
                </table>
                """;
        List<ParsedResultRow> rows = feed.parseResultsHtml(resultsHtml);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).bibNumber()).isEqualTo("2242");
        assertThat(rows.get(0).fullName()).isEqualTo("Kristiyan Ivanov");
        assertThat(rows.get(0).gender()).isEqualTo(Gender.M);
        assertThat(rows.get(0).finishTime().formatClock()).isEqualTo("02:10:35");
        assertThat(rows.get(1).gender()).isEqualTo(Gender.F);
    }

    @Test
    void rejectsGranFondoCyclingAndParsesTracksportDecimalDistancesFromAnchorText() {
        assertThat(ResultSanityValidator.hasNonRunningSportKeyword("Gran Fondo 2026")).isTrue();
        assertThat(ResultSanityValidator.hasNonRunningSportKeyword("Giro di Lyaskovets Kids Race")).isTrue();
        assertThat(ResultSanityValidator.hasNonRunningSportKeyword("TRI Legend Batak 2026")).isTrue();
        assertThat(ResultSanityValidator.hasNonRunningSportKeyword("ДЛШ КОЛОКРОС, КУПА ДОЛЧИНИ")).isTrue();
        assertThat(ResultSanityValidator.hasNonRunningSportKeyword("Ски и дъски 2027 - Мальовица")).isTrue();
        assertThat(ResultSanityValidator.isNonRunningRoute("UCI MEN 40-44")).isTrue();
        assertThat(ResultSanityValidator.hasNonRunningSportKeyword("12-ти Маратон на приятелството Плевен 2026")).isFalse();
        assertThat(ResultSanityValidator.isAnonymousPlaceholderName("Бегач")).isTrue();
        assertThat(ResultSanityValidator.isAnonymousPlaceholderName("Unknown Runner")).isTrue();
        assertThat(ResultSanityValidator.isAnonymousPlaceholderName("Слави Савов")).isFalse();
        assertThat(ResultSanityValidator.hasNonRunningSportKeyword("Danube 24h Run 2026")).isFalse();
        assertThat(ResultSanityValidator.isTimedOrBackyardRace("Danube 24h Run 2026")).isTrue();
        assertThat(ResultSanityValidator.hasNonRunningSportKeyword("Wolf Backyard Ultra 2025")).isFalse();
        assertThat(ResultSanityValidator.isTimedOrBackyardRace("Wolf Backyard Ultra 2025")).isTrue();
        assertThat(ResultSanityValidator.hasNonRunningSportKeyword("BUSINESS RUN SOFIA 2026")).isTrue();
        // 5 hours for a 10 km winner (30:00/km) must be rejected as a timed ultra / wrong distance
        assertThat(ResultSanityValidator.isPlausibleWinnerTime(new java.math.BigDecimal("10.0"), 5L * 3600L * 1000L)).isFalse();
        assertThat(ResultSanityValidator.isPlausibleWinnerTime(new java.math.BigDecimal("10.0"), 34L * 60L * 1000L)).isTrue();

        TracksportCalendarDiscoverySource ts = new TracksportCalendarDiscoverySource();
        DiscoveredRace stub = new DiscoveredRace(
                "ts12thplevenfriendshipmarathon2026",
                "12-ти Маратон на приятелството Плевен 2026",
                "Pleven",
                "Pleven",
                java.time.OffsetDateTime.parse("2026-05-17T09:00:00+03:00"),
                RaceSurface.ROAD,
                RaceStatus.COMPLETED,
                "Pleven Marathon",
                "https://tracksport.live/r/12th-pleven-friendship-marathon-2026",
                null,
                null,
                List.of()
        );
        String html = """
                <a href="https://tracksport.live/r/12th-pleven-friendship-marathon-2026/route/maraton-422-km-7">Маратон 42.2 км</a>
                <a href="https://tracksport.live/r/12th-pleven-friendship-marathon-2026/route/polumaraton-211-km-4">Полумаратон 21.1 km</a>
                <a href="https://tracksport.live/r/12th-pleven-friendship-marathon-2026/route/1055-km">Четвърт маратон 10.5...</a>
                <a href="https://tracksport.live/r/12th-pleven-friendship-marathon-2026/route/shhafeta-2-x-1055-km-4">Щафета 2 х 10.55 км</a>
                """;
        List<DiscoveredRace.DiscoveredDistance> dists = ts.parseResultRoutesHtml(stub, html);
        assertThat(dists).extracting(DiscoveredRace.DiscoveredDistance::label)
                .containsExactly("42.2 km", "21.1 km", "10.55 km");
    }

    @Test
    void vitosha100PicksRunnersListOverCyclistListAndSkipsIntermediateSplitDnfs() throws Exception {
        RaceResultFeedProvider provider = new RaceResultFeedProvider(objectMapper);
        String vitoshaConfigJson = """
                {
                  "Tab": {
                    "Config": {
                      "Lists": [
                        {"Name": "03-Results DAY1|Results Short", "Contest": "0", "ShowAs": "Results Cyclist", "Mode": "", "Format": "V"},
                        {"Name": "07-Results DAY 2|Result DUATHLON FINAL 2025", "Contest": "3", "ShowAs": "Results Duathlon", "Mode": "", "Format": "V"},
                        {"Name": "07-Results DAY 2|Results_DAY 2_FINAL 2025", "Contest": "0", "ShowAs": "Results Runners", "Mode": "", "Format": "V"}
                      ]
                    }
                  }
                }
                """;
        var selected = provider.pickBestResultList(objectMapper.readTree(vitoshaConfigJson), "2");
        assertThat(selected.name()).isEqualTo("07-Results DAY 2|Results_DAY 2_FINAL 2025");
        assertThat(selected.contestParam()).isEqualTo("0");

        String vitoshaListJson = """
                {
                  "DataFields": ["BIB","ID","Rank_pos_2_new","DisplayName1","COUNTRY.ALPHA3","COUNTRY.FLAG","CLUB","AGE_R_D2","LastSplitName_2","LastSplit_2","Gap_2"],
                  "data": {
                    "#1_Female": [
                      ["2029","1945","1.","Mariya NIKOLOVA","BGR","[img]","","1. (F 40-54)","Finished","08:48:14","-"],
                      ["2681","2027","2.","Емилия ХРИСТОВА","BGR","[img]","Локо (Пд)","2. (F 40-54)","Finished","13:45:41","+4:57:27"],
                      ["5500","3600","DNF","Stopped Runner","BGR","[img]","","","Bosnek 45km","04:12:00","-"]
                    ]
                  }
                }
                """;
        List<ParsedResultRow> rows = provider.parseResultListJson(vitoshaListJson);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).fullName()).isEqualTo("Mariya NIKOLOVA");
        assertThat(rows.get(0).bibNumber()).isEqualTo("2029");
        assertThat(rows.get(0).birthYear()).isNull();
        assertThat(rows.get(0).finishTime().formatClock()).isEqualTo("08:48:14");
        assertThat(rows.get(1).bibNumber()).isEqualTo("2681");
        assertThat(rows.get(1).birthYear()).isNull();
    }

    @Test
    void krosDianaYambolMapsExactLocalLoopDistancesAndRejectsSubWr2kPace() throws Exception {
        RaceTimingBgDiscoverySource discovery = new RaceTimingBgDiscoverySource(objectMapper);
        String dianaConfigJson = """
                {
                  "contests": {
                    "1": "Масов старт -Жени",
                    "2": "Масов старт - Мъже",
                    "3": "Момичета под 16 г.",
                    "4": "Момчета под 16 г.",
                    "5": "Девойки под 18 г.",
                    "6": "Юноши под 18 г.",
                    "7": "Девойки под 20 г.",
                    "8": "Юноши под 20 г.",
                    "9": "Жени",
                    "10": "Mъже",
                    "11": "Училища"
                  },
                  "splits": [
                    {"Contest": "1", "Name": "Lap1"}, {"Contest": "1", "Name": "Finish"},
                    {"Contest": "9", "Name": "Lap1"}, {"Contest": "9", "Name": "Finish"},
                    {"Contest": "10", "Name": "Lap1"}, {"Contest": "10", "Name": "Finish"}
                  ]
                }
                """;
        List<DiscoveredRace.DiscoveredDistance> dists = discovery.parseRaceResultContests(
                "432538", "Крос \"Диана\"-Ямбол 2026", RaceSurface.CROSS_COUNTRY, dianaConfigJson
        );
        assertThat(dists).extracting(DiscoveredRace.DiscoveredDistance::label)
                .containsExactlyInAnyOrder("1 km", "1.5 km", "2 km", "3 km", "5 km");

        // 04:37 is impossible for 2 km (2:18.5/km beats the 2000m World Record!) but valid for 1.5 km (3:05/km)
        assertThat(ResultSanityValidator.isPlausibleRunningTime(
                new java.math.BigDecimal("2.0"), bg.runscore.domain.model.RaceTime.parse("00:04:37")
        )).isFalse();
        assertThat(ResultSanityValidator.isPlausibleRunningTime(
                new java.math.BigDecimal("1.5"), bg.runscore.domain.model.RaceTime.parse("00:04:37")
        )).isTrue();
    }

    @Test
    void auditFixesCyrillicKmOverridesStaleSlugAndRejectsTracksportOvtAndTrailSeriesDnf() {
        // 1. Cyrillic "5 км градски крос" must override stale cloned URL slug "8-km-...",
        //    and full "DECATHLON Persenk Ultra 50KM" must override truncated sidebar "DECATHLON Persenk Ul..."
        TracksportCalendarDiscoverySource ts = new TracksportCalendarDiscoverySource();
        DiscoveredRace stub = new DiscoveredRace(
                "tsbiagaisnas2026", "Бягай с нас 2026", "Троян", "Троян",
                java.time.OffsetDateTime.parse("2026-10-04T10:00:00+03:00"),
                RaceSurface.CROSS_COUNTRY, RaceStatus.COMPLETED, "Troian",
                "https://tracksport.live/r/biagai-s-nas-2026", null, null, List.of()
        );
        String html = """
                <a href="https://tracksport.live/r/biagai-s-nas-2026/route/3-km-smesen-gradski-treil-kros-3">3 км градски крос</a>
                <a href="https://tracksport.live/r/biagai-s-nas-2026/route/8-km-smesen-gradski-treil-kros-3">5 км градски крос</a>
                <a href="https://tracksport.live/r/biagai-s-nas-2026/route/decathlon-wild-boar-ultra-115k-3">DECATHLON Persenk Ul...</a>
                <a href="https://tracksport.live/r/biagai-s-nas-2026/route/decathlon-wild-boar-ultra-115k-3">DECATHLON Persenk Ultra 50KM</a>
                <a href="https://tracksport.live/r/biagai-s-nas-2026/route/emtb-48-km">EMTB 48 km</a>
                """;
        List<DiscoveredRace.DiscoveredDistance> dists = ts.parseResultRoutesHtml(stub, html);
        assertThat(dists).extracting(DiscoveredRace.DiscoveredDistance::label)
                .containsExactly("3 km", "5 km", "50 km");

        // 2. Tracksport `ovt` (over time / cutoff) must be rejected while `has-finished` passes
        bg.runscore.domain.sync.TracksportLiveFeedProvider tsFeed = new bg.runscore.domain.sync.TracksportLiveFeedProvider();
        String tsResults = """
                <div class="results-tbody">
                  <div class="results-tr fin has-finished pointer" itemprop="competitor">
                    <div class="results-td"><meta itemprop="name" content="BibNumber"><span itemprop="value">101</span></div>
                    <div class="results-td name"><strong itemprop="name">Georgi Zhekov</strong></div>
                    <div class="results-td">Club A</div>
                    <div class="results-td">Men</div>
                    <div class="results-td"><meta itemprop="name" content="OfficialTime"><b itemprop="value">04:57:09</b></div>
                  </div>
                  <div class="results-tr ovt pointer" itemprop="competitor">
                    <div class="results-td"><meta itemprop="name" content="BibNumber"><span itemprop="value">373</span></div>
                    <div class="results-td name"><strong itemprop="name">Tsvetelin Shekerov</strong></div>
                    <div class="results-td">Club B</div>
                    <div class="results-td">Men</div>
                    <div class="results-td"><meta itemprop="name" content="OfficialTime"><b itemprop="value">03:12:38</b></div>
                  </div>
                </div>
                """;
        List<ParsedResultRow> tsRows = tsFeed.parseRouteHtml(tsResults);
        assertThat(tsRows).hasSize(1);
        assertThat(tsRows.get(0).fullName()).isEqualTo("Georgi Zhekov");

        // 3. TrailSeries DNF rows and untagged sections must never leak into #dist=6
        bg.runscore.domain.sync.TrailSeriesFeedProvider trailFeed = new bg.runscore.domain.sync.TrailSeriesFeedProvider();
        String trailHtml = """
                <h3>19КМ МЪЖЕ</h3>
                <table>
                  <tr><td>1</td><td>Nikolay</td><td>Danovski</td><td>5kmrun</td><td>35</td><td>01:11:02</td><td>01:45:31</td></tr>
                </table>
                <table>
                  <tr><td>6КМ МЪЖЕ</td><td>First name</td><td>Last name</td><td>Team</td><td>Number</td><td>Finish</td></tr>
                  <tr><td>1</td><td>Yoan</td><td>Magerov</td><td>5kmrun</td><td>233</td><td>00:27:09</td></tr>
                  <tr><td>DNF</td><td>Elena</td><td>Balykova</td><td></td><td>112</td><td>00:18:34</td><td>–</td></tr>
                </table>
                """;
        List<ParsedResultRow> trailRows = trailFeed.parseResultsHtml(trailHtml, new java.math.BigDecimal("6"));
        assertThat(trailRows).hasSize(1);
        assertThat(trailRows.get(0).fullName()).isEqualTo("Yoan Magerov");

        // 4. Sofia 10K impossible 25:20 (< 26:24 WR) must be rejected while 30:13 passes
        assertThat(ResultSanityValidator.isPlausibleRunningTime(
                new java.math.BigDecimal("10.0"), bg.runscore.domain.model.RaceTime.parse("00:25:20")
        )).isFalse();
        assertThat(ResultSanityValidator.isPlausibleRunningTime(
                new java.math.BigDecimal("10.0"), bg.runscore.domain.model.RaceTime.parse("00:30:13")
        )).isTrue();
    }

    @Test
    void unknownDistanceRoadEventUsesMainCourse8KmInsteadOfBogus10KmFallback() throws Exception {
        RaceTimingBgDiscoverySource rtbg = new RaceTimingBgDiscoverySource(objectMapper);
        String html = """
                <html><head><title>Ямбол рън - 12.05.2024 - Времеизмерване | Race Timing BG</title></head>
                <body><script>let rrp=new RRPublish(document.getElementById("divRRPublish"), 288001, "results");</script></body></html>
                """;
        DiscoveredRace race = rtbg.parseEventPage("https://racetimingbg.com/event/yambol-ran-12-05-2024/", html, false);
        assertThat(race).isNotNull();
        assertThat(race.distances()).hasSize(1);
        assertThat(race.distances().get(0).label()).isEqualTo("Main Course");
        assertThat(race.distances().get(0).distanceKm()).isEqualByComparingTo("8.00");

        String configJson = """
                {
                  "contests": {
                    "1": "Individual"
                  }
                }
                """;
        List<DiscoveredRace.DiscoveredDistance> contestDistances = rtbg.parseRaceResultContests(
                "288001", "Ямбол рън 2024", RaceSurface.ROAD, configJson
        );
        assertThat(contestDistances).hasSize(1);
        assertThat(contestDistances.get(0).label()).isEqualTo("Main Course");
        assertThat(contestDistances.get(0).distanceKm()).isEqualByComparingTo("8.00");
    }
}
