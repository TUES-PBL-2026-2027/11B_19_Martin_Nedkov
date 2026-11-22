package bg.runscore.domain.importer;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.ResultStatus;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Concrete {@link TimingImporter} for standard CSV exports.
 * Expected columns: bib,name,gender,birth_year,club,category,time[,status]
 * Supports both Cyrillic and Latin names, HH:MM:SS or MM:SS times, and optional header row.
 */
@Component
public class CsvTimingImporter implements TimingImporter {

    @Override
    public boolean supports(String format) {
        return format != null && format.equalsIgnoreCase("csv");
    }

    @Override
    public List<ParsedResultRow> parse(String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            throw new IllegalArgumentException("CSV content must not be blank");
        }

        String[] lines = rawContent.split("\\r?\\n");
        List<ParsedResultRow> rows = new ArrayList<>();

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                continue;
            }
            String[] cols = line.split(",", -1);
            if (i == 0 && cols[0].trim().equalsIgnoreCase("bib")) {
                continue; // skip header row
            }
            if (cols.length < 7) {
                throw new IllegalArgumentException(
                        "Invalid CSV row at line " + (i + 1)
                                + ": expected at least 7 columns (bib,name,gender,birth_year,club,category,time)"
                );
            }

            String bib = cols[0].trim();
            String fullName = cols[1].trim();
            if (fullName.isEmpty()) {
                throw new IllegalArgumentException("Runner name is blank at line " + (i + 1));
            }
            Gender gender = Gender.fromDbValue(cols[2]);
            Integer birthYear = cols[3].trim().isEmpty() ? null : Integer.parseInt(cols[3].trim());
            String club = cols[4].trim().isEmpty() ? null : cols[4].trim();
            String category = cols[5].trim().isEmpty() ? null : cols[5].trim();
            String rawTime = cols[6].trim();
            ResultStatus status = (cols.length >= 8 && !cols[7].trim().isEmpty())
                    ? ResultStatus.fromDbValue(cols[7])
                    : (rawTime.isEmpty() ? ResultStatus.DNF : ResultStatus.FINISHED);

            RaceTime finishTime = rawTime.isEmpty() ? null : RaceTime.parse(rawTime);

            rows.add(new ParsedResultRow(
                    bib.isEmpty() ? null : bib,
                    fullName,
                    gender,
                    birthYear,
                    club,
                    category,
                    status,
                    finishTime
            ));
        }

        if (rows.isEmpty()) {
            throw new IllegalArgumentException("CSV contained no result rows");
        }
        return rows;
    }
}
