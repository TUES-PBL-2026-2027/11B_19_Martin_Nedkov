package bg.runscore.domain.importer;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.ResultStatus;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Concrete {@link TimingImporter} for standard Road/Trail CSV exports AND
 * Bulgarian Athletics Federation (БФЛА) Track & Cross-Country sheets.
 * Supports comma (,), semicolon (;), and tab (\t) delimiters, quoted fields,
 * English & Bulgarian column headers, fractional track times (14:32.45),
 * and headerless 7-column CSVs.
 */
@Component
public class CsvTimingImporter implements TimingImporter {

    @Override
    public boolean supports(String format) {
        return format != null && (format.equalsIgnoreCase("csv") || format.equalsIgnoreCase("tsv"));
    }

    @Override
    public List<ParsedResultRow> parse(String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            throw new IllegalArgumentException("CSV content must not be blank");
        }

        String normalized = rawContent.startsWith("\uFEFF") ? rawContent.substring(1) : rawContent;
        String[] lines = normalized.split("\\r?\\n");
        char delimiter = detectDelimiter(lines);

        List<ParsedResultRow> rows = new ArrayList<>();
        Map<String, Integer> headerMap = null;

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                continue;
            }
            List<String> cols = splitLine(line, delimiter);

            if (headerMap == null && rows.isEmpty() && isHeaderRow(cols)) {
                headerMap = mapHeaders(cols);
                continue;
            }

            ParsedResultRow parsed = (headerMap != null && !headerMap.isEmpty())
                    ? parseMappedRow(cols, headerMap, i + 1)
                    : parsePositionalRow(cols, i + 1);
            rows.add(parsed);
        }

        if (rows.isEmpty()) {
            throw new IllegalArgumentException("CSV contained no result rows");
        }
        return rows;
    }

    private ParsedResultRow parsePositionalRow(List<String> cols, int lineNum) {
        if (cols.size() < 7) {
            throw new IllegalArgumentException(
                    "Invalid CSV row at line " + lineNum
                            + ": expected at least 7 columns (bib,name,gender,birth_year,club,category,time)"
            );
        }
        String bib = cols.get(0).trim();
        String fullName = cols.get(1).trim();
        if (fullName.isEmpty()) {
            throw new IllegalArgumentException("Runner name is blank at line " + lineNum);
        }
        Gender gender = Gender.fromDbValue(cols.get(2));
        Integer birthYear = parseBirthYear(cols.get(3), lineNum);
        String club = blankToNull(cols.get(4));
        String category = blankToNull(cols.get(5));
        String rawTime = cols.get(6).trim();
        ResultStatus status = (cols.size() >= 8 && !cols.get(7).trim().isEmpty())
                ? ResultStatus.fromDbValue(cols.get(7))
                : (rawTime.isEmpty() ? ResultStatus.DNF : ResultStatus.FINISHED);

        RaceTime finishTime = parseOptionalTime(rawTime, status);
        return new ParsedResultRow(
                blankToNull(bib), fullName, gender, birthYear, club, category, status, finishTime
        );
    }

    private ParsedResultRow parseMappedRow(List<String> cols, Map<String, Integer> map, int lineNum) {
        String fullName = getCol(cols, map.get("name"));
        if (fullName.isEmpty()) {
            String first = getCol(cols, map.get("first_name"));
            String last = getCol(cols, map.get("last_name"));
            fullName = (first + " " + last).trim();
        }
        if (fullName.isEmpty()) {
            throw new IllegalArgumentException("Runner name is blank at line " + lineNum);
        }

        String bib = blankToNull(getCol(cols, map.get("bib")));
        String rawGender = getCol(cols, map.get("gender"));
        Gender gender = rawGender.isEmpty() ? Gender.OTHER : Gender.fromDbValue(rawGender);
        Integer birthYear = parseBirthYear(getCol(cols, map.get("birth_year")), lineNum);
        String club = blankToNull(getCol(cols, map.get("club")));
        String category = blankToNull(getCol(cols, map.get("category")));
        String nationality = ResultSanityValidator.normalizeNationality(getCol(cols, map.get("nationality")));
        String rawTime = getCol(cols, map.get("time"));
        String rawStatus = getCol(cols, map.get("status"));

        ResultStatus status;
        if (!rawStatus.isEmpty()) {
            status = ResultStatus.fromDbValue(rawStatus);
        } else if (rawTime.isEmpty() || rawTime.equalsIgnoreCase("dnf") || rawTime.equalsIgnoreCase("нф")) {
            status = ResultStatus.DNF;
        } else if (rawTime.equalsIgnoreCase("dns") || rawTime.equalsIgnoreCase("нс")) {
            status = ResultStatus.DNS;
        } else if (rawTime.equalsIgnoreCase("dsq") || rawTime.equalsIgnoreCase("dq")) {
            status = ResultStatus.DSQ;
        } else {
            status = ResultStatus.FINISHED;
        }

        RaceTime finishTime = parseOptionalTime(rawTime, status);
        return new ParsedResultRow(bib, fullName, gender, birthYear, club, category, status, finishTime, null, null, nationality);
    }

    private RaceTime parseOptionalTime(String rawTime, ResultStatus status) {
        if (rawTime == null || rawTime.isBlank()) {
            return null;
        }
        String upper = rawTime.trim().toUpperCase(Locale.ROOT);
        if (upper.equals("DNF") || upper.equals("DNS") || upper.equals("DSQ") || upper.equals("DQ")
                || upper.equals("НФ") || upper.equals("НС") || upper.equals("-")) {
            return null;
        }
        if (status != ResultStatus.FINISHED && status != ResultStatus.RUNNING) {
            return null;
        }
        return RaceTime.parse(rawTime);
    }

    private Integer parseBirthYear(String raw, int lineNum) {
        if (raw == null || raw.isBlank()) return null;
        String trimmed = raw.trim();
        if (trimmed.equals("-")) return null;
        try {
            int year = Integer.parseInt(trimmed);
            if (year >= 0 && year <= 99) {
                year += (year <= 25 ? 2000 : 1900);
            }
            return year;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid birth year '" + trimmed + "' at line " + lineNum);
        }
    }

    private char detectDelimiter(String[] lines) {
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            int commas = countOutsideQuotes(line, ',');
            int semicolons = countOutsideQuotes(line, ';');
            int tabs = countOutsideQuotes(line, '\t');
            if (tabs >= semicolons && tabs >= commas && tabs >= 2) return '\t';
            if (semicolons > commas && semicolons >= 2) return ';';
            return ',';
        }
        return ',';
    }

    private int countOutsideQuotes(String line, char target) {
        boolean inQuotes = false;
        int count = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') inQuotes = !inQuotes;
            else if (!inQuotes && c == target) count++;
        }
        return count;
    }

    private List<String> splitLine(String line, char delimiter) {
        List<String> out = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == delimiter && !inQuotes) {
                out.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        out.add(current.toString().trim());
        return out;
    }

    private boolean isHeaderRow(List<String> cols) {
        int hits = 0;
        for (String col : cols) {
            String h = col.trim().toLowerCase(Locale.ROOT);
            if (h.equals("bib") || h.equals("номер") || h.equals("ст. номер") || h.equals("name")
                    || h.equals("име") || h.equals("състезател") || h.equals("атлет")
                    || h.equals("gender") || h.equals("пол") || h.equals("time")
                    || h.equals("време") || h.equals("резултат") || h.equals("club")
                    || h.equals("клуб") || h.equals("отбор")) {
                hits++;
            }
        }
        return hits >= 2;
    }

    private Map<String, Integer> mapHeaders(List<String> cols) {
        Map<String, Integer> map = new HashMap<>();
        for (int i = 0; i < cols.size(); i++) {
            String h = cols.get(i).trim().toLowerCase(Locale.ROOT);
            if (h.equals("bib") || h.equals("номер") || h.equals("ст. номер") || h.equals("start_no")) {
                map.putIfAbsent("bib", i);
            } else if (h.equals("name") || h.equals("full_name") || h.equals("fullname")
                    || h.equals("име") || h.equals("състезател") || h.equals("атлет") || h.equals("име и фамилия")) {
                map.putIfAbsent("name", i);
            } else if (h.equals("first_name") || h.equals("firstname") || h.equals("собствено име")) {
                map.putIfAbsent("first_name", i);
            } else if (h.equals("last_name") || h.equals("lastname") || h.equals("фамилия")) {
                map.putIfAbsent("last_name", i);
            } else if (h.equals("gender") || h.equals("sex") || h.equals("пол")) {
                map.putIfAbsent("gender", i);
            } else if (h.equals("birth_year") || h.equals("yob") || h.equals("year")
                    || h.equals("година") || h.equals("роден") || h.equals("г.р.")) {
                map.putIfAbsent("birth_year", i);
            } else if (h.equals("club") || h.equals("team") || h.equals("клуб") || h.equals("отбор")) {
                map.putIfAbsent("club", i);
            } else if (h.equals("category") || h.equals("age_group") || h.equals("категория") || h.equals("възраст")) {
                map.putIfAbsent("category", i);
            } else if (h.equals("time") || h.equals("finish_time") || h.equals("result")
                    || h.equals("време") || h.equals("резултат")) {
                map.putIfAbsent("time", i);
            } else if (h.equals("status") || h.equals("статус")) {
                map.putIfAbsent("status", i);
            } else if (h.equals("nationality") || h.equals("country") || h.equals("nat")
                    || h.equals("nation") || h.equals("държава") || h.equals("националност")) {
                map.putIfAbsent("nationality", i);
            }
        }
        return map;
    }

    private String getCol(List<String> cols, Integer idx) {
        if (idx == null || idx < 0 || idx >= cols.size()) {
            return "";
        }
        return cols.get(idx).trim();
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
