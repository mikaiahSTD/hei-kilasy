package hei.school.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests of the window that closes on a fixed day, without any database nor Spring context.
 */
class FixedDeadlineTest {

    private static final LocalDate DEADLINE = LocalDate.of(2026, 11, 10);

    private final FixedDeadline window = new FixedDeadline(DEADLINE);

    @Test
    @DisplayName("a submission sent on the day of the deadline is not late")
    void isNotLateOnTheDeadlineDay() {
        assertThat(window.isLate(LocalDateTime.of(2026, 11, 10, 23, 59))).isFalse();
    }

    @Test
    @DisplayName("a submission sent after the day of the deadline is late")
    void isLateTheDayAfterTheDeadline() {
        assertThat(window.isLate(LocalDateTime.of(2026, 11, 11, 0, 0))).isTrue();
    }

    @Test
    @DisplayName("an exercise without deadline has no late submission")
    void isNeverLateWithoutDeadline() {
        FixedDeadline openWindow = new FixedDeadline(null);

        assertThat(openWindow.isLate(LocalDateTime.of(2026, 11, 11, 0, 0))).isFalse();
    }

    @Test
    @DisplayName("a submission on time has no penalty")
    void hasNoPenaltyOnTime() {
        assertThat(window.penaltyRate(LocalDateTime.of(2026, 11, 9, 18, 0))).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(window.penaltyRate(LocalDateTime.of(2026, 11, 10, 23, 59))).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("an exercise without deadline has no penalty")
    void hasNoPenaltyWithoutDeadline() {
        FixedDeadline openWindow = new FixedDeadline(null);

        assertThat(openWindow.penaltyRate(LocalDateTime.of(2026, 11, 20, 10, 0)))
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("the penalty is 10 % per started day of delay")
    void losesATenthPerStartedDay() {
        assertThat(window.penaltyRate(LocalDateTime.of(2026, 11, 11, 0, 1))).isEqualByComparingTo("0.1");
        assertThat(window.penaltyRate(LocalDateTime.of(2026, 11, 13, 10, 0))).isEqualByComparingTo("0.3");
    }

    @Test
    @DisplayName("the penalty stops at 50 %")
    void stopsThePenaltyAtHalfTheGrade() {
        assertThat(window.penaltyRate(LocalDateTime.of(2026, 11, 18, 15, 0))).isEqualByComparingTo("0.5");
        assertThat(window.penaltyRate(LocalDateTime.of(2027, 1, 1, 0, 0))).isEqualByComparingTo("0.5");
    }
}
