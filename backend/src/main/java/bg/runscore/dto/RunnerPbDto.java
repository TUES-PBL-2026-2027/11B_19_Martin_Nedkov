package bg.runscore.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record RunnerPbDto(
        UUID id,
        BigDecimal distanceKm,
        String distanceLabel,
        long pbTimeMs,
        String pbFormatted,
        String pbPacePerKm,
        String raceName,
        OffsetDateTime achievedOn,
        String verificationSource,
        String proofUrl
) {
}
