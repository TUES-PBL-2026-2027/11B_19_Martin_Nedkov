package bg.runscore.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record RunnerPbDto(
        BigDecimal distanceKm,
        String distanceLabel,
        long pbTimeMs,
        String pbFormatted,
        String pbPacePerKm,
        String raceName,
        OffsetDateTime achievedOn
) {
}
