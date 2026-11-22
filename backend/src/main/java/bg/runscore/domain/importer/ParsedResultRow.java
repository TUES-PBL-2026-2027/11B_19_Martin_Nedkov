package bg.runscore.domain.importer;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.ResultStatus;

public record ParsedResultRow(
        String bibNumber,
        String fullName,
        Gender gender,
        Integer birthYear,
        String club,
        String category,
        ResultStatus status,
        RaceTime finishTime
) {
}
