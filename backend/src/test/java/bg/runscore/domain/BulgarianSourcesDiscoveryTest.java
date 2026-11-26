package bg.runscore.domain;

import bg.runscore.domain.discovery.DiscoveredRace;
import bg.runscore.domain.discovery.KalendarByaganeDiscoverySource;
import bg.runscore.domain.discovery.RaceTimingBgDiscoverySource;
import bg.runscore.domain.importer.ParsedResultRow;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceStatus;
import bg.runscore.domain.model.RaceSurface;
import bg.runscore.domain.sync.RaceResultFeedProvider;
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
}
