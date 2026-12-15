package hei.school.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests of the window that closes after a duration, without any database nor Spring context.
 */
class TimeLimitTest {

    private static final LocalDateTime STARTED_AT = LocalDateTime.of(2026, 11, 10, 14, 0);

    private final TimeLimit window = new TimeLimit(STARTED_AT, Duration.ofMinutes(30));

    @Test
    @DisplayName("a submission sent before the end of the window is not late")
    void isNotLateBeforeTheEnd() {
        assertThat(window.isLate(STARTED_AT)).isFalse();
        assertThat(window.isLate(STARTED_AT.plusMinutes(29))).isFalse();
        assertThat(window.isLate(STARTED_AT.plusMinutes(30))).isFalse();
    }

    @Test
    @DisplayName("a submission sent after the end of the window is late")
    void isLateAfterTheEnd() {
        assertThat(window.isLate(STARTED_AT.plusMinutes(30).plusSeconds(1))).isTrue();
        assertThat(window.isLate(STARTED_AT.plusHours(2))).isTrue();
    }

    @Test
    @DisplayName("the window ends when the duration is over")
    void tellsWhenItEnds() {
        assertThat(window.endsAt()).isEqualTo(STARTED_AT.plusMinutes(30));
    }

    @Test
    @DisplayName("a window without start is refused")
    void refusesAMissingStart() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new TimeLimit(null, Duration.ofMinutes(30)))
                .withMessage("Le moment de démarrage est obligatoire");
    }

    @Test
    @DisplayName("a window without duration, or with a negative one, is refused")
    void refusesAnInvalidDuration() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new TimeLimit(STARTED_AT, null))
                .withMessage("La durée doit être strictement positive");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new TimeLimit(STARTED_AT, Duration.ZERO))
                .withMessage("La durée doit être strictement positive");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new TimeLimit(STARTED_AT, Duration.ofMinutes(-1)))
                .withMessage("La durée doit être strictement positive");
    }
}
