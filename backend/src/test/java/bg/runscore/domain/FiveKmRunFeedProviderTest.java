package bg.runscore.domain;

import bg.runscore.domain.importer.ParsedResultRow;
import bg.runscore.domain.model.Gender;
import bg.runscore.domain.sync.FiveKmRunFeedProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FiveKmRunFeedProviderTest {

    private final FiveKmRunFeedProvider provider = new FiveKmRunFeedProvider(new ObjectMapper());

    @Test
    void parsesRealFiveKmRunHtmlRowsWithCyrillicAndLatinNames() throws Exception {
        String sampleHtml = """
                <table><tbody>
                <tr data-result-row data-key="0" data-values="{&quot;rank&quot;:1,&quot;id&quot;:38111,&quot;name&quot;:&quot;Николай Христов&quot;,&quot;time&quot;:1160,&quot;age&quot;:&quot;30–34&quot;,&quot;sex&quot;:&quot;Мъж&quot;}"></tr>
                <tr data-result-row data-key="1" data-values="{&quot;rank&quot;:2,&quot;id&quot;:23378,&quot;name&quot;:&quot;Elena Petrova&quot;,&quot;time&quot;:1253,&quot;age&quot;:&quot;25–29&quot;,&quot;sex&quot;:&quot;Жена&quot;}"></tr>
                </tbody></table>
                """;

        List<ParsedResultRow> rows = provider.parseEventHtml(sampleHtml);

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).bibNumber()).isEqualTo("38111");
        assertThat(rows.get(0).fullName()).isEqualTo("Николай Христов");
        assertThat(rows.get(0).gender()).isEqualTo(Gender.M);
        assertThat(rows.get(0).club()).isNull();
        assertThat(rows.get(0).finishTime().formatClock()).isEqualTo("00:19:20");
        assertThat(rows.get(0).category()).isEqualTo("M 30–34");

        assertThat(rows.get(1).fullName()).isEqualTo("Elena Petrova");
        assertThat(rows.get(1).gender()).isEqualTo(Gender.F);
        assertThat(rows.get(1).finishTime().formatClock()).isEqualTo("00:20:53");
    }
}
