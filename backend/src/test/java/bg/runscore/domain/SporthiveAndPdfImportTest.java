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
}
