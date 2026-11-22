package bg.runscore.domain;

import bg.runscore.domain.importer.CsvTimingImporter;
import bg.runscore.domain.importer.ParsedResultRow;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.ResultStatus;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CsvTimingImporterTest {

    private final CsvTimingImporter importer = new CsvTimingImporter();

    @Test
    void parsesBulgarianCsvWithHeaderAndMissingDnfTime() {
        String csv = """
                bib,name,gender,birth_year,club,category,time,status
                301,Петър Георгиев,М,1995,Begach,M30-39,00:18:30,finished
                302,Anna Ivanova,F,2001,5kmrun Sofia,F20-29,21:15,
                303,Николай Тодоров,M,1990,,M30-39,,dnf
                """;

        assertThat(importer.supports("csv")).isTrue();
        List<ParsedResultRow> rows = importer.parse(csv);

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).fullName()).isEqualTo("Петър Георгиев");
        assertThat(rows.get(0).gender()).isEqualTo(Gender.M);
        assertThat(rows.get(0).finishTime().formatClock()).isEqualTo("00:18:30");

        assertThat(rows.get(1).status()).isEqualTo(ResultStatus.FINISHED);
        assertThat(rows.get(1).finishTime().formatClock()).isEqualTo("00:21:15");

        assertThat(rows.get(2).status()).isEqualTo(ResultStatus.DNF);
        assertThat(rows.get(2).finishTime()).isNull();
    }
}
