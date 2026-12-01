package bg.runscore.domain;

import bg.runscore.domain.discovery.BulgarianSporthiveMarathonsDiscoverySource;
import bg.runscore.domain.discovery.DiscoveredRace;
import bg.runscore.domain.importer.ParsedResultRow;
import bg.runscore.domain.importer.PdfTimingImporter;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.sync.SporthiveFeedProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SporthiveAndPdfImportTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void sporthiveParsesVarna2026UuidAnd2025NumericParticipants() throws Exception {
        BulgarianSporthiveMarathonsDiscoverySource discovery = new BulgarianSporthiveMarathonsDiscoverySource(objectMapper);
        String eventJson = """
                {
                  "id": "e73bc2fb-4882-4e0c-83c4-5eead295bae5",
                  "eventName": "Marathon Varna 2026",
                  "date": "2026-05-17T09:30:00",
                  "location": "Varna"
                }
                """;
        String racesJson = """
                [
                  {"id":"a2df6677-ba9f-4f30-b908-c7247adc2096","raceName":"10 km Distance","distanceInMeter":10000,"classificationsCount":947},
                  {"id":"8d41dab4-4098-44e8-9ed1-dcd998057b72","raceName":"Half Marathon Distance","distanceInMeter":21100,"classificationsCount":751},
                  {"id":"b1f753b2-0c07-45a3-8404-7bbafacb5934","raceName":"Marathon Distance","distanceInMeter":42200,"classificationsCount":242},
                  {"id":"relay-skip","raceName":"Corporate Relay","distanceInMeter":42200,"classificationsCount":40}
                ]
                """;

        DiscoveredRace race = discovery.parseSporthiveEventJson(
                "e73bc2fb-4882-4e0c-83c4-5eead295bae5",
                eventJson,
                racesJson,
                "Varna",
                "Marathon Varna",
                "https://marathonvarna42km.com/bg/rezultati",
                2024
        );
        assertThat(race).isNotNull();
        assertThat(race.city()).isEqualTo("Varna");
        assertThat(race.distances()).extracting(DiscoveredRace.DiscoveredDistance::label)
                .containsExactly("10 km", "21.1 km", "42.2 km");

        SporthiveFeedProvider provider = new SporthiveFeedProvider(objectMapper);
        String participantsJson = """
                {
                  "content": [
                    {
                      "name": "Chudomir  Chernogorov",
                      "raceCategory": "18-44",
                      "gender": "M",
                      "bib": "2690",
                      "gunTimeOfParticipant": "00:34:45.000",
                      "chipTimeOfParticipant": "00:34:45.000",
                      "dns": false,
                      "dsq": false
                    },
                    {
                      "name": "Bernard Too",
                      "gender": "M",
                      "bib": "101",
                      "gunTimeOfParticipant": "02:22:23.8900000",
                      "chipTimeOfParticipant": "02:22:23.8900000",
                      "dns": false,
                      "dsq": false
                    },
                    {
                      "name": "DNS Runner",
                      "gender": "F",
                      "bib": "999",
                      "gunTimeOfParticipant": "00:00:00.000",
                      "dns": true,
                      "dsq": false
                    }
                  ]
                }
                """;
        List<ParsedResultRow> rows = provider.parseParticipantsPage(participantsJson);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).fullName()).isEqualTo("Chudomir Chernogorov");
        assertThat(rows.get(0).bibNumber()).isEqualTo("2690");
        assertThat(rows.get(0).finishTime().formatClock()).isEqualTo("00:34:45");
        assertThat(rows.get(1).finishTime().formatClock()).isEqualTo("02:22:23");
    }

    @Test
    void pdfTimingImporterExtractsRunnersFromRealPdfBytes() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                cs.setLeading(15f);
                cs.newLineAtOffset(40, 720);
                cs.showText("Official Results - Sofia 10K");
                cs.newLine();
                cs.showText("1 104 Ivan Petrov 1995 M Begach 00:33:42");
                cs.newLine();
                cs.showText("2 215 Elena Stoyanova 1998 F SK Atlet 00:38:15");
                cs.endText();
            }
            doc.save(baos);
        }

        PdfTimingImporter importer = new PdfTimingImporter();
        List<ParsedResultRow> rows = importer.parsePdfBytes(baos.toByteArray());

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).bibNumber()).isEqualTo("104");
        assertThat(rows.get(0).fullName()).isEqualTo("Ivan Petrov");
        assertThat(rows.get(0).birthYear()).isEqualTo(1995);
        assertThat(rows.get(0).gender()).isEqualTo(Gender.M);
        assertThat(rows.get(0).finishTime().formatClock()).isEqualTo("00:33:42");

        assertThat(rows.get(1).fullName()).isEqualTo("Elena Stoyanova");
        assertThat(rows.get(1).gender()).isEqualTo(Gender.F);
        assertThat(rows.get(1).finishTime().formatClock()).isEqualTo("00:38:15");
    }

    @Test
    void parsesSofiaMarathon2023And2024OfficialPdfTablesAndEnforcesWomenWorldRecordFloor() {
        PdfTimingImporter importer = new PdfTimingImporter();
        String sofiaPdfText = """
                position name bib gender nat YoB Time
                1 SHEDRACK KIPTOO KIMAIYO 5 Male KEN 1992 02:15:04
                2 CORNELIUS KIBIWOTT CHEPKOK2 Male KEN 1993 02:15:25
                3 Valentine Benedek-Jebet 6003 Female KEN 1997 01:12:04
                4 3821 BUL Ivo Balabanov Male 00:32:01 00:32:00
                DNS Rene Mayr 703 Male AUT 1981
                Zarya Salova 661 Female BUL DNF DNF
                """;
        List<ParsedResultRow> rows = importer.parseExtractedText(sofiaPdfText);
        assertThat(rows).hasSize(4);
        assertThat(rows.get(0).fullName()).isEqualTo("SHEDRACK KIPTOO KIMAIYO");
        assertThat(rows.get(0).bibNumber()).isEqualTo("5");
        assertThat(rows.get(0).birthYear()).isEqualTo(1992);
        assertThat(rows.get(0).club()).isNull();
        assertThat(rows.get(1).fullName()).isEqualTo("CORNELIUS KIBIWOTT CHEPKOK");
        assertThat(rows.get(1).bibNumber()).isEqualTo("2");
        assertThat(rows.get(2).fullName()).isEqualTo("Valentine Benedek-Jebet");
        assertThat(rows.get(2).bibNumber()).isEqualTo("6003");
        assertThat(rows.get(2).gender()).isEqualTo(Gender.F);
        assertThat(rows.get(3).fullName()).isEqualTo("Ivo Balabanov");
        assertThat(rows.get(3).bibNumber()).isEqualTo("3821");
        assertThat(rows.get(3).finishTime().formatClock()).isEqualTo("00:32:00");

        // Women's Half Marathon WR is 1:02:52 — 1:02:28 for F must be rejected while 1:04:35 for M passes
        assertThat(bg.runscore.domain.importer.ResultSanityValidator.isPlausibleRunningTime(
                new java.math.BigDecimal("21.1"), Gender.F, bg.runscore.domain.model.RaceTime.parse("01:02:28")
        )).isFalse();
        assertThat(bg.runscore.domain.importer.ResultSanityValidator.isPlausibleRunningTime(
                new java.math.BigDecimal("21.1"), Gender.F, bg.runscore.domain.model.RaceTime.parse("01:12:04")
        )).isTrue();
        assertThat(bg.runscore.domain.importer.ResultSanityValidator.isPlausibleRunningTime(
                new java.math.BigDecimal("21.1"), Gender.M, bg.runscore.domain.model.RaceTime.parse("01:04:35")
        )).isTrue();
    }

    @Test
    void pdfTimingImporterFixesChipAnomaliesExcelMmSsZeroAndStuckGender() {
        PdfTimingImporter importer = new PdfTimingImporter();

        // 1. Sofia 2023 Half Marathon corrupted chip time (#15 01:19:27 gun / 01:03:39 chip)
        String sofia2023Half = """
                position name bib gender nat gunTime chipTime
                1 Albert Tonui 2472 Male KEN 01:05:36 01:05:36
                15 Кольо Сърдъмов 1856 Male BUL 01:19:27 01:03:39
                16 Nikolay Demerdzhiev 1848 Male BUL 01:19:46 01:19:41
                """;
        List<ParsedResultRow> halfRows = importer.parseExtractedText(sofia2023Half);
        assertThat(halfRows).hasSize(3);
        assertThat(halfRows.get(0).nationality()).isEqualTo("KEN");
        assertThat(halfRows.get(1).fullName()).isEqualTo("Кольо Сърдъмов");
        assertThat(halfRows.get(1).nationality()).isEqualTo("BUL");
        assertThat(halfRows.get(1).finishTime().formatClock()).isEqualTo("01:19:27");
        assertThat(halfRows.get(2).finishTime().formatClock()).isEqualTo("01:19:41");

        // 2. Sofia 2024 10K Excel MM:SS:00 format + 1h+ HH:MM:SS
        String sofia2024_10k = """
                position name bib gender nat YoB gunTime chipTime
                1 Ivo Balabanov 3815 Male BUL 1997 30:12:00 30:12:00
                2 Stoyan Vladkov 5218 Male BUL 1991 31:04:00 31:04:00
                3 Martin Balabanov 6293 Male BUL 2002 32:06:00 32:06:00
                4 Nikolay Nachev 5477 Male BUL 1998 32:27:00 32:26:00
                500 Ivan Petrov 4001 Male BUL 1990 01:02:15 01:01:50
                """;
        List<ParsedResultRow> tenKRows = importer.parseExtractedText(sofia2024_10k);
        assertThat(tenKRows).hasSize(5);
        assertThat(tenKRows.get(0).finishTime().formatClock()).isEqualTo("00:30:12");
        assertThat(tenKRows.get(3).finishTime().formatClock()).isEqualTo("00:32:26");
        assertThat(tenKRows.get(4).finishTime().formatClock()).isEqualTo("01:01:50");

        // 3. Sofia 2023 10K stuck "NameMale" without space
        String sofia2023_10k = """
                position overall name bib gender nat bornIn
                1 3821 BUL Ivo Balabanov Male 00:32:01 00:32:00
                5 3891 BUL Stilian AleksandrovMale 00:36:54 00:36:53
                """;
        List<ParsedResultRow> stuckRows = importer.parseExtractedText(sofia2023_10k);
        assertThat(stuckRows).hasSize(2);
        assertThat(stuckRows.get(1).fullName()).isEqualTo("Stilian Aleksandrov");
        assertThat(stuckRows.get(1).bibNumber()).isEqualTo("3891");
        assertThat(stuckRows.get(1).gender()).isEqualTo(Gender.M);
        assertThat(stuckRows.get(1).finishTime().formatClock()).isEqualTo("00:36:53");
    }

    @Test
    void sporthiveSkipsDnfAndNonPositivePositionAndAppliesChipGuard() throws Exception {
        SporthiveFeedProvider provider = new SporthiveFeedProvider(new com.fasterxml.jackson.databind.ObjectMapper());
        String json = """
                {
                  "content": [
                    {
                      "name": "Leader Runner",
                      "bib": "10",
                      "gender": "M",
                      "country": "KE",
                      "overallPosition": 1,
                      "gunTimeOfParticipant": "01:05:00.000",
                      "chipTimeOfParticipant": "01:05:00.000"
                    },
                    {
                      "name": "Glitch Chip",
                      "bib": "11",
                      "gender": "M",
                      "country": "BG",
                      "overallPosition": 2,
                      "gunTimeOfParticipant": "01:20:00.000",
                      "chipTimeOfParticipant": "01:04:00.000"
                    },
                    {
                      "name": "Did Not Finish",
                      "bib": "12",
                      "gender": "F",
                      "dnf": true,
                      "overallPosition": 3,
                      "gunTimeOfParticipant": "00:30:00.000",
                      "chipTimeOfParticipant": "00:30:00.000"
                    },
                    {
                      "name": "Zero Pos",
                      "bib": "13",
                      "gender": "M",
                      "overallPosition": 0,
                      "gunTimeOfParticipant": "01:10:00.000",
                      "chipTimeOfParticipant": "01:10:00.000"
                    }
                  ]
                }
                """;
        List<ParsedResultRow> rows = provider.parseParticipantsPage(json);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).nationality()).isEqualTo("KEN");
        assertThat(rows.get(1).fullName()).isEqualTo("Glitch Chip");
        assertThat(rows.get(1).nationality()).isEqualTo("BUL");
        assertThat(rows.get(1).finishTime().formatClock()).isEqualTo("01:20:00");
    }
}
