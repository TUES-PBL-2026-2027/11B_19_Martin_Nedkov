package bg.runscore.domain.importer;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.ResultStatus;
import bg.runscore.domain.transliteration.BulgarianTransliterator;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses official race result PDFs (БФЛА track/cross-country protocols, municipal marathons,
 * timing exports) using Apache PDFBox at zero external/AI cost.
 */
@Component
public class PdfTimingImporter implements TimingImporter {

    private static final int MAX_PDF_BYTES = 15 * 1024 * 1024; // 15 MB safety guard

    @Override
    public boolean supports(String format) {
        return format != null && format.equalsIgnoreCase("pdf");
    }

    @Override
    public List<ParsedResultRow> parse(String rawContent) {
        return parseExtractedText(rawContent);
    }

    @Override
    public List<ParsedResultRow> parseBytes(byte[] rawBytes) {
        return parsePdfBytes(rawBytes);
    }

    private static final Pattern TIME_TOKEN = Pattern.compile(
            "(?<![+\\-\\d:])(\\d{1,2}:\\d{2}(?::\\d{2})?(?:[.,]\\d{1,3})?)(?![\\d:])"
    );
    private static final Pattern YEAR_TOKEN = Pattern.compile("\\b(19[3-9]\\d|20[0-2]\\d)\\b");
    private static final Pattern GENDER_TOKEN = Pattern.compile(
            "(?:^|\\s)(M|F|W|М|Ж|MALE|FEMALE|MEN|WOMEN|МЪЖЕ|ЖЕНИ)(?:$|\\s)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern LEADING_NUMBERS = Pattern.compile("^\\s*(\\d{1,5})\\.?\\s+(?:(\\d{1,6})\\s+)?(.*)$");
    private static final Pattern NAME_PAIR = Pattern.compile(
            "([\\p{L}][\\p{L}'\\-]{1,}(?:\\s+[\\p{L}][\\p{L}'\\-]{1,}){1,2})"
    );

    private static final Pattern NON_FINISHER_LINE = Pattern.compile(
            "(?:^|\\s)(?:DNS|DNF|DSQ|DISQ|DISQUALIFIED|DQ|OVT|OOT|ДИСКВАЛИФИЦ\\S*)(?:$|\\s)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern EXCEL_MM_SS_ZERO = Pattern.compile("^(1\\d|[2-5]\\d):([0-5]\\d):00$");
    // Structured MYLAPS / Sofia Marathon tabular row before Time:
    // e.g. "1 SHEDRACK KIPTOO KIMAIYO 5 Male KEN 1992" or "1 Marinela Nineva 2249 Female BUL"
    private static final Pattern MYLAPS_ROW_BEFORE_TIME = Pattern.compile(
            "^(\\d{1,5})\\.?\\s+([\\p{L}][\\p{L}'\\-.\\s]{2,}?)\\s*(\\d{1,6})(?:\\s+(?i:(Male|Female|M|F|W|М|Ж))|(?<=[\\p{L}\\d])(Male|Female))\\b(?:\\s+([A-Z]{2,3}))?(?:\\s+(19\\d{2}|20[0-1]\\d))?\\s*$",
            Pattern.UNICODE_CASE
    );
    // Structured Sofia 2023 10K row before Time:
    // e.g. "1 3821 BUL Ivo Balabanov Male" or "5 3891 BUL Stilian AleksandrovMale"
    private static final Pattern BIB_NAT_NAME_BEFORE_TIME = Pattern.compile(
            "^(\\d{1,5})\\.?\\s+(\\d{1,6})\\s+([A-Z]{2,3})\\s+([\\p{L}][\\p{L}'\\-.\\s]{2,}?)(?:\\s+(?i:(Male|Female|M|F|W|М|Ж))|(?<=[\\p{L}])(Male|Female))\\b(?:\\s+(19\\d{2}|20[0-1]\\d))?\\s*$",
            Pattern.UNICODE_CASE
    );

    public List<ParsedResultRow> parsePdfBytes(byte[] pdfBytes) {
        if (pdfBytes == null || pdfBytes.length == 0) {
            throw new IllegalArgumentException("Uploaded PDF file is empty");
        }
        if (pdfBytes.length > MAX_PDF_BYTES) {
            throw new IllegalArgumentException("PDF file exceeds the 15 MB limit");
        }

        String extractedText;
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(false);
            extractedText = stripper.getText(document);
        } catch (IOException ex) {
            throw new IllegalArgumentException("Could not read PDF file: " + ex.getMessage(), ex);
        }

        return parseExtractedText(extractedText);
    }

    public List<ParsedResultRow> parseExtractedText(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("No readable text found in PDF (scanned image PDFs need OCR first)");
        }

        List<ParsedResultRow> rows = new ArrayList<>();
        Set<String> seenRunners = new HashSet<>();
        Set<String> seenBibs = new HashSet<>();
        Gender sectionGender = Gender.OTHER;

        String[] lines = text.split("\\r?\\n");
        boolean excelMmSsZero = detectExcelMmSsZeroFormat(lines);
        RaceTime officialWinnerTime = null;

        for (String rawLine : lines) {
            String line = rawLine.replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
            if (line.length() < 8) {
                continue;
            }

            String lowerLine = line.toLowerCase(Locale.ROOT);
            if (!TIME_TOKEN.matcher(line).find()) {
                if (lowerLine.contains("жени") || lowerLine.contains("women") || lowerLine.contains("female")) {
                    sectionGender = Gender.F;
                } else if (lowerLine.contains("мъже") || lowerLine.contains("men") || lowerLine.contains("male")) {
                    sectionGender = Gender.M;
                }
                continue;
            }

            // Skip header/footer metadata or non-finisher (DNS/DNF/DSQ) lines
            if (lowerLine.startsWith("page ") || lowerLine.startsWith("стр.") || lowerLine.contains("printed ")
                    || NON_FINISHER_LINE.matcher(line).find()) {
                continue;
            }

            // Extract finish time (prefer the first HH:MM:SS or MM:SS time token that is not a +gap)
            List<RaceTime> foundTimes = new ArrayList<>();
            Matcher tm = TIME_TOKEN.matcher(line);
            int firstTimeStart = -1;
            while (tm.find()) {
                String token = tm.group(1);
                // Ignore pace tokens like "4:12 /km"
                String after = line.substring(tm.end()).trim().toLowerCase(Locale.ROOT);
                if (after.startsWith("/km") || after.startsWith("/км") || after.startsWith("min/km")) {
                    continue;
                }
                if (excelMmSsZero) {
                    token = normalizeExcelTimeToken(token);
                }
                try {
                    RaceTime parsed = RaceTime.parse(token);
                    if (parsed.toMillis() > 0) {
                        if (firstTimeStart < 0) firstTimeStart = tm.start();
                        foundTimes.add(parsed);
                    }
                } catch (IllegalArgumentException ignored) {
                    // ignore invalid clock patterns
                }
            }
            if (foundTimes.isEmpty()) {
                continue;
            }

            String beforeTime = firstTimeStart > 0 ? line.substring(0, firstTimeStart).trim() : line;

            // Fast-path 1: Official MYLAPS / Sofia Marathon tabular row ("Pos Name Bib Gender [NAT] [YoB]")
            Matcher mylapsMatcher = MYLAPS_ROW_BEFORE_TIME.matcher(beforeTime);
            if (mylapsMatcher.matches()) {
                Integer officialRank = parsePositiveInt(mylapsMatcher.group(1));
                RaceTime finishTime = selectPdfFinishTime(foundTimes, officialRank, officialWinnerTime);
                if (officialWinnerTime == null || (officialRank != null && officialRank == 1)) {
                    officialWinnerTime = finishTime;
                }
                String mName = mylapsMatcher.group(2).replaceAll("\\s+", " ").trim();
                String mBib = mylapsMatcher.group(3).trim();
                String genderStr = mylapsMatcher.group(4) != null ? mylapsMatcher.group(4) : mylapsMatcher.group(5);
                Gender mGender = parseGender(genderStr);
                String mNationality = ResultSanityValidator.normalizeNationality(mylapsMatcher.group(6));
                Integer mBirthYear = mylapsMatcher.group(7) != null ? Integer.parseInt(mylapsMatcher.group(7)) : null;
                String norm = BulgarianTransliterator.normalizeName(mName);
                if (!norm.isEmpty() && seenRunners.add(norm)) {
                    String sBib = (!mBib.isEmpty() && seenBibs.add(mBib)) ? mBib : null;
                    rows.add(new ParsedResultRow(sBib, mName, mGender, mBirthYear, null, mGender.getDbValue(), ResultStatus.FINISHED, finishTime, null, null, mNationality));
                }
                continue;
            }

            // Fast-path 2: Official Sofia 2023 10K tabular row ("Pos Bib NAT Name Gender [YoB]")
            Matcher bibNatMatcher = BIB_NAT_NAME_BEFORE_TIME.matcher(beforeTime);
            if (bibNatMatcher.matches()) {
                Integer officialRank = parsePositiveInt(bibNatMatcher.group(1));
                RaceTime finishTime = selectPdfFinishTime(foundTimes, officialRank, officialWinnerTime);
                if (officialWinnerTime == null || (officialRank != null && officialRank == 1)) {
                    officialWinnerTime = finishTime;
                }
                String mBib = bibNatMatcher.group(2).trim();
                String mNationality = ResultSanityValidator.normalizeNationality(bibNatMatcher.group(3));
                String mName = bibNatMatcher.group(4).replaceAll("\\s+", " ").trim();
                String genderStr = bibNatMatcher.group(5) != null ? bibNatMatcher.group(5) : bibNatMatcher.group(6);
                Gender mGender = parseGender(genderStr);
                Integer mBirthYear = bibNatMatcher.group(7) != null ? Integer.parseInt(bibNatMatcher.group(7)) : null;
                String norm = BulgarianTransliterator.normalizeName(mName);
                if (!norm.isEmpty() && seenRunners.add(norm)) {
                    String sBib = (!mBib.isEmpty() && seenBibs.add(mBib)) ? mBib : null;
                    rows.add(new ParsedResultRow(sBib, mName, mGender, mBirthYear, null, mGender.getDbValue(), ResultStatus.FINISHED, finishTime, null, null, mNationality));
                }
                continue;
            }

            String bib = null;
            Integer officialRank = null;
            String remainder = beforeTime;

            Matcher lm = LEADING_NUMBERS.matcher(beforeTime);
            if (lm.matches()) {
                String firstNum = lm.group(1);
                String secondNum = lm.group(2);
                remainder = lm.group(3).trim();
                officialRank = parsePositiveInt(firstNum);
                bib = secondNum != null ? secondNum : firstNum;
            }

            RaceTime finishTime = selectPdfFinishTime(foundTimes, officialRank, officialWinnerTime);
            if (officialWinnerTime == null || (officialRank != null && officialRank == 1)) {
                officialWinnerTime = finishTime;
            }

            // Extract birth year if present (preserve column boundary with '|')
            Integer birthYear = null;
            Matcher ym = YEAR_TOKEN.matcher(remainder);
            if (ym.find()) {
                birthYear = Integer.parseInt(ym.group(1));
                remainder = (remainder.substring(0, ym.start()) + " | " + remainder.substring(ym.end())).trim();
            }

            // Extract gender token if present (preserve column boundary with '|')
            Gender gender = sectionGender;
            Matcher gm = GENDER_TOKEN.matcher(remainder);
            if (gm.find()) {
                gender = parseGender(gm.group(1));
                remainder = (remainder.substring(0, gm.start()) + " | " + remainder.substring(gm.end())).trim();
            }

            // Extract athlete name (2–3 word alphabetic sequence within a single column)
            Matcher nm = NAME_PAIR.matcher(remainder);
            if (!nm.find()) {
                continue;
            }
            String fullName = nm.group(1).replaceAll("\\s+", " ").trim();
            String normalized = BulgarianTransliterator.normalizeName(fullName);
            if (normalized.isEmpty() || !seenRunners.add(normalized)) {
                continue;
            }

            // Anything meaningful after the name is likely club/team
            String afterName = remainder.substring(nm.end())
                    .replace("|", " ")
                    .replaceAll("^[^\\p{L}\\p{Nd}]+", "")
                    .replaceAll("\\s+", " ")
                    .trim();
            String club = null;
            String nationality = null;
            if (afterName.matches("^[A-Z]{2,3}$")) {
                nationality = ResultSanityValidator.normalizeNationality(afterName);
            } else if (afterName.length() >= 2 && afterName.length() <= 60) {
                club = afterName;
            }

            String safeBib = (bib != null && !bib.isBlank() && seenBibs.add(bib)) ? bib : null;

            rows.add(new ParsedResultRow(
                    safeBib,
                    fullName,
                    gender,
                    birthYear,
                    club,
                    gender.getDbValue(),
                    ResultStatus.FINISHED,
                    finishTime,
                    null,
                    null,
                    nationality
            ));
        }

        if (rows.isEmpty()) {
            throw new IllegalArgumentException(
                    "Could not detect any runner result rows in this PDF. Ensure it contains selectable text with names and finish times."
            );
        }
        return rows;
    }

    private RaceTime selectPdfFinishTime(
            List<RaceTime> foundTimes,
            Integer officialRank,
            RaceTime officialWinnerTime
    ) {
        if (foundTimes.size() < 2) {
            return foundTimes.get(0);
        }
        RaceTime gunTime = foundTimes.get(0);
        RaceTime chipTime = foundTimes.get(foundTimes.size() - 1);
        return ResultSanityValidator.selectReliableFinishTime(gunTime, chipTime, officialRank, officialWinnerTime);
    }

    private boolean detectExcelMmSsZeroFormat(String[] lines) {
        int sampledTimeLines = 0;
        int excelZeroLines = 0;
        for (String rawLine : lines) {
            String line = rawLine.replace('\u00A0', ' ').trim();
            if (line.length() < 8) continue;
            Matcher tm = TIME_TOKEN.matcher(line);
            if (!tm.find()) continue;
            sampledTimeLines++;
            if (EXCEL_MM_SS_ZERO.matcher(tm.group(1)).matches()) {
                excelZeroLines++;
            }
            if (sampledTimeLines >= 30) {
                break;
            }
        }
        return excelZeroLines >= 3 && excelZeroLines * 2 >= sampledTimeLines;
    }

    private String normalizeExcelTimeToken(String token) {
        Matcher m = EXCEL_MM_SS_ZERO.matcher(token);
        if (m.matches()) {
            return "00:" + m.group(1) + ":" + m.group(2);
        }
        return token;
    }

    private Integer parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            int v = Integer.parseInt(raw.trim());
            return v > 0 ? v : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private Gender parseGender(String token) {
        String lower = token.trim().toLowerCase(Locale.ROOT);
        if (lower.equals("f") || lower.equals("w") || lower.equals("ж")
                || lower.equals("female") || lower.equals("women") || lower.equals("жени")) {
            return Gender.F;
        }
        if (lower.equals("m") || lower.equals("м")
                || lower.equals("male") || lower.equals("men") || lower.equals("мъже")) {
            return Gender.M;
        }
        return Gender.OTHER;
    }
}
