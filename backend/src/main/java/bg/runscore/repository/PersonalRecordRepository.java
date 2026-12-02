package bg.runscore.repository;

import bg.runscore.domain.model.VerificationSource;
import bg.runscore.dto.RunnerPbDto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface PersonalRecordRepository {

    List<RunnerPbDto> findOfficialRacePersonalBests(UUID runnerId);

    List<RunnerPbDto> findCustomPersonalRecords(UUID runnerId);

    RunnerPbDto insertPersonalRecord(
            UUID runnerId,
            String distanceLabel,
            BigDecimal distanceKm,
            long timeMs,
            LocalDate achievedDate,
            String eventName,
            VerificationSource source,
            String proofUrl,
            String externalActivityId
    );

    boolean deletePersonalRecord(UUID runnerId, UUID recordId);
}
