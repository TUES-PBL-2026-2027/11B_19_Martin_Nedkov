package bg.runscore.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record RaceEditionDto(
        UUID id,
        String slug,
        String name,
        int editionYear,
        OffsetDateTime startDate,
        String status,
        int finishersCount
) {
}
