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
}
