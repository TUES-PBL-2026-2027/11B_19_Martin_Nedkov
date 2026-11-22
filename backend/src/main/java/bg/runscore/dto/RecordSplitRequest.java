package bg.runscore.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record RecordSplitRequest(
        @NotNull UUID checkpointId,
        @NotBlank String bibNumber,
        /**
         * Optional manual elapsed time ("HH:MM:SS" or "MM:SS").
         * When omitted, the server computes elapsed time automatically from race start_time -> now.
         */
        String elapsedTime
) {
}
