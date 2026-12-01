package bg.runscore.domain.importer;

import bg.runscore.domain.model.Gender;
import bg.runscore.domain.model.RaceTime;
import bg.runscore.domain.model.ResultStatus;

import java.math.BigDecimal;

public record ParsedResultRow(
        String bibNumber,
        String fullName,
        Gender gender,
        Integer birthYear,
        String club,
        String category,
        ResultStatus status,
        RaceTime finishTime,
        BigDecimal distanceAchievedKm,
        Integer lapsCompleted,
        String nationality
) {
    public ParsedResultRow(
            String bibNumber,
            String fullName,
            Gender gender,
            Integer birthYear,
            String club,
            String category,
            ResultStatus status,
            RaceTime finishTime
    ) {
        this(bibNumber, fullName, gender, birthYear, club, category, status, finishTime, null, null, null);
    }

    public ParsedResultRow(
            String bibNumber,
            String fullName,
            Gender gender,
            Integer birthYear,
            String club,
            String category,
            ResultStatus status,
            RaceTime finishTime,
            BigDecimal distanceAchievedKm,
            Integer lapsCompleted
    ) {
        this(bibNumber, fullName, gender, birthYear, club, category, status, finishTime,
                distanceAchievedKm, lapsCompleted, null);
    }
}
