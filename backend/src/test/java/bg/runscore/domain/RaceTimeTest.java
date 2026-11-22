package bg.runscore.domain;

import bg.runscore.domain.model.RaceTime;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RaceTimeTest {

    @Test
    void parsesAndFormatsStandardAndUltraDurations() {
        RaceTime fiveK = RaceTime.parse("19:42");
        assertThat(fiveK.formatClock()).isEqualTo("00:19:42");
        assertThat(fiveK.formatPacePerKm(new BigDecimal("5.00"))).isEqualTo("3:56");

        RaceTime ultra = RaceTime.parse("26:15:09");
        assertThat(ultra.formatClock()).isEqualTo("26:15:09");
    }

    @Test
    void rejectsInvalidDurations() {
        assertThatThrownBy(() -> RaceTime.ofMillis(0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RaceTime.parse("12:75"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
