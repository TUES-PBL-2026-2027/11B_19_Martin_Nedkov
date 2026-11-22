package bg.runscore.domain;

import bg.runscore.domain.importer.CsvTimingImporter;
import bg.runscore.domain.model.Checkpoint;
import bg.runscore.domain.sync.DemoLiveSimulationProvider;
import bg.runscore.domain.sync.HttpCsvFeedProvider;
import bg.runscore.domain.sync.SyncContext;
import bg.runscore.domain.sync.SyncPayload;
import bg.runscore.dto.LiveStandingDto;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SyncProvidersTest {

    @Test
    void demoLiveSimulatorAdvancesTrailingRunnerToNextCheckpoint() {
        DemoLiveSimulationProvider provider = new DemoLiveSimulationProvider();
        UUID distId = UUID.randomUUID();
        Checkpoint cp1 = new Checkpoint(UUID.randomUUID(), distId, "Кладница", new BigDecimal("28.00"), 2);
        Checkpoint cp2 = new Checkpoint(UUID.randomUUID(), distId, "Чуйпетлово", new BigDecimal("50.00"), 3);

        LiveStandingDto leader = new LiveStandingDto(
                1, "701", "Димитър Колев", "M", "Vitosha Trail", "running",
                "100 km Trail", "Чуйпетлово", new BigDecimal("50.00"),
                16_860_000L, "04:41:00", "5:37", OffsetDateTime.now()
        );
        LiveStandingDto trailing = new LiveStandingDto(
                2, "703", "Георги Стоянов", "M", "Plovdiv Runners", "running",
                "100 km Trail", "Кладница", new BigDecimal("28.00"),
                10_140_000L, "02:49:00", "6:02", OffsetDateTime.now()
        );

        SyncContext context = new SyncContext(
                UUID.randomUUID(), "vitosha-100-live-demo", distId, null,
                List.of(cp1, cp2), List.of(leader, trailing)
        );

        SyncPayload payload = provider.fetchUpdates(context);

        assertThat(payload.liveSplits()).hasSize(1);
        assertThat(payload.liveSplits().get(0).bibNumber()).isEqualTo("703");
        assertThat(payload.liveSplits().get(0).checkpointId()).isEqualTo(cp2.getId());
        assertThat(payload.liveSplits().get(0).elapsedTime().toMillis()).isGreaterThan(trailing.elapsedMs());
    }

    @Test
    void httpCsvProviderRejectsMissingOrNonHttpUrls() {
        HttpCsvFeedProvider provider = new HttpCsvFeedProvider(new CsvTimingImporter());
        SyncContext badContext = new SyncContext(
                UUID.randomUUID(), "sofia-marathon-2026", UUID.randomUUID(), "ftp://invalid.bg/results.csv",
                List.of(), List.of()
        );

        assertThatThrownBy(() -> provider.fetchUpdates(badContext))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("http://");
    }
}
