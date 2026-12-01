package bg.runscore.domain;

import bg.runscore.domain.importer.CsvTimingImporter;
import bg.runscore.domain.importer.ParsedResultRow;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.ResultStatus;
import bg.runscore.domain.sync.RaceResultFeedProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RaceResultAndBflaImportTest {

    private final RaceResultFeedProvider raceResultProvider = new RaceResultFeedProvider(new ObjectMapper());
    private final CsvTimingImporter csvImporter = new CsvTimingImporter();

    @Test
    void parsesMyRaceResultFlatAndGroupedJsonPayloads() throws Exception {
        String flatJson = """
                {
                  "DataFields": ["Bib", "DisplayName", "Sex", "YOB", "Club", "AgeGroup", "FinishTime"],
                  "data": [
                    ["104", "PETROV, Ivan", "M", "1994", "Begach", "M30-39", "02:34:18"],
                    ["215", "Мария Николова", "F", "1996", "SK Atlet", "F30-39", "02:58:42"]
                  ]
                }
                """;

        List<ParsedResultRow> flatRows = raceResultProvider.parseResultListJson(flatJson);
        assertThat(flatRows).hasSize(2);
        assertThat(flatRows.get(0).bibNumber()).isEqualTo("104");
        assertThat(flatRows.get(0).fullName()).isEqualTo("Ivan PETROV");
        assertThat(flatRows.get(0).gender()).isEqualTo(Gender.M);
        assertThat(flatRows.get(0).birthYear()).isEqualTo(1994);
        assertThat(flatRows.get(0).club()).isEqualTo("Begach");
        assertThat(flatRows.get(0).finishTime().formatClock()).isEqualTo("02:34:18");

        assertThat(flatRows.get(1).fullName()).isEqualTo("Мария Николова");
        assertThat(flatRows.get(1).gender()).isEqualTo(Gender.F);

        String groupedJson = """
                {
                  "data": {
                    "#1_Men": [
                      ["1", "301", "Georgi Dimitrov", "1991", "01:12:45"]
                    ],
                    "#2_Women": [
                      ["1", "412", "Елена Стоянова", "1995", "01:21:10"]
                    ]
                  }
                }
                """;

        List<ParsedResultRow> groupedRows = raceResultProvider.parseResultListJson(groupedJson);
        assertThat(groupedRows).hasSize(2);
        assertThat(groupedRows.get(0).gender()).isEqualTo(Gender.M);
        assertThat(groupedRows.get(1).gender()).isEqualTo(Gender.F);
        assertThat(groupedRows.get(1).finishTime().formatClock()).isEqualTo("01:21:10");
    }

    @Test
    void parsesBflaTrackAndCrossCountrySemicolonCsvWithFractionalTimes() {
        String bflaCsv = """
                Номер;Име;Пол;Година;Клуб;Категория;Време
                101;Иван Димитров;М;2004;"СК Атлет, София";U23;14:32.45
                102;Мария Петрова;Ж;06;ЦСКА София;U20;03:58,12
                103;Георги Колев;М;1999;Локомотив Пловдив;Мъже;DNF
                """;

        List<ParsedResultRow> rows = csvImporter.parse(bflaCsv);

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).bibNumber()).isEqualTo("101");
        assertThat(rows.get(0).fullName()).isEqualTo("Иван Димитров");
        assertThat(rows.get(0).gender()).isEqualTo(Gender.M);
        assertThat(rows.get(0).birthYear()).isEqualTo(2004);
        assertThat(rows.get(0).club()).isEqualTo("СК Атлет, София");
        assertThat(rows.get(0).finishTime()).isEqualTo(RaceTime.ofMillis((14 * 60 + 32) * 1000L + 450L));

        assertThat(rows.get(1).birthYear()).isEqualTo(2006);
        assertThat(rows.get(1).gender()).isEqualTo(Gender.F);
        assertThat(rows.get(1).finishTime()).isEqualTo(RaceTime.ofMillis((3 * 60 + 58) * 1000L + 120L));

        assertThat(rows.get(2).status()).isEqualTo(ResultStatus.DNF);
        assertThat(rows.get(2).finishTime()).isNull();
    }

    @Test
    void rejectsDsqAndIncompleteSplitRowsAndAppliesChipGuardInRaceResult() throws Exception {
        String sofia5kJson = """
                {
                  "DataFields": ["BIB", "ID", "WithStatus([GenderRank.p])", "FLNAME", "YEAR", "NATION.IOCNAME", "CLUB", "Finish.GUN", "Finish.CHIP"],
                  "data": {
                    "#1_5K": {
                      "#1_Female": [
                        ["10964", "1632", "1.", "Militsa MIRCHEVA", "1994", "BUL", "Atlet", "17:02", "17:01"],
                        ["11715", "2382", "DSQ", "Viktoria Angelova", "1974", "BUL", "", "15:43", "15:43"]
                      ]
                    }
                  }
                }
                """;
        List<ParsedResultRow> sofiaRows = raceResultProvider.parseResultListJson(sofia5kJson);
        assertThat(sofiaRows).hasSize(1);
        assertThat(sofiaRows.get(0).fullName()).isEqualTo("Militsa MIRCHEVA");
        assertThat(sofiaRows.get(0).nationality()).isEqualTo("BUL");

        String liveSplitJson = """
                {
                  "DataFields": ["BIB", "ID", "Start([GenderRank.P])", "DisplayName", "SEX", "CLUB", "LastSplitNameFull", "Start([{LastSplit}.GUN])", "Started([{LastSplit}])"],
                  "data": {
                    "#1_10 km": {
                      "#2_Male": [
                        ["1086", "1057", "1.", "Lyubomir IVANOV", "m", "", "Finished", "35:48", "35:47"],
                        ["1106", "1014", "2.", "Mihail TSVETANOV", "m", "", "Start/Finish (5 km)", "28:11", "28:11"],
                        ["1107", "1015", "-", "Not Finished", "m", "", "", "29:00", "29:00"]
                      ]
                    }
                  }
                }
                """;
        List<ParsedResultRow> liveRows = raceResultProvider.parseResultListJson(liveSplitJson);
        assertThat(liveRows).hasSize(1);
        assertThat(liveRows.get(0).fullName()).isEqualTo("Lyubomir IVANOV");

        // Ensure "#1_Marathon" matches contest "4" ("Marathon") rather than contest "1" ("Half Marathon")
        String sofiaMarathonJson = """
                {
                  "DataFields": ["BIB", "ID", "WithStatus([GenderRank.p])", "FLNAME", "YEAR", "NATION.IOCNAME", "CLUB", "Finish.GUN", "Finish.CHIP"],
                  "data": {
                    "#1_Marathon": {
                      "#2_Male": [
                        ["3", "6431", "1.", "Kennedy Kipkemoi RONO", "1989", "KEN", "", "2:15:21", "2:15:21"]
                      ]
                    }
                  }
                }
                """;
        List<ParsedResultRow> marathonRows = raceResultProvider.parseResultListJson(
                sofiaMarathonJson,
                java.util.Set.of("4"),
                java.util.Map.of("1", "Half Marathon", "4", "Marathon")
        );
        assertThat(marathonRows).hasSize(1);
        assertThat(marathonRows.get(0).fullName()).isEqualTo("Kennedy Kipkemoi RONO");
        assertThat(marathonRows.get(0).nationality()).isEqualTo("KEN");
    }
}
