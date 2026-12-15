package hei.school.domain;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * The window of an exercise that closes on a fixed day.
 *
 * <p>This record holds the lateness rule of Kilasy: a submission sent after the day of the
 * deadline is late, and it loses 10 % of its grade per started day of delay (50 % at most). An
 * exercise without deadline has no late submission.
 *
 * @param deadline the day after which a submission is late, {@code null} when the exercise has none
 */
public record FixedDeadline(LocalDate deadline) implements SubmissionWindow {

    /** Share of the grade lost per started day of delay. */
    public static final BigDecimal PENALTY_PER_DAY = new BigDecimal("0.1");

    /** Number of days of delay after which the penalty stops growing. */
    public static final int MAX_PENALTY_DAYS = 5;

    private static final long MINUTES_PER_DAY = 1440;

    @Override
    public boolean isLate(LocalDateTime submittedAt) {
        return deadline != null && submittedAt.toLocalDate().isAfter(deadline);
    }

    /**
     * Gives the share of the grade lost by a late submission: 10 % per started day of delay,
     * 50 % at most.
     *
     * @param submittedAt the moment of the submission
     * @return the penalty rate, between 0 and 0.5
     */
    public BigDecimal penaltyRate(LocalDateTime submittedAt) {
        if (deadline == null) {
            return BigDecimal.ZERO;
        }
        long minutesLate = Duration.between(deadline.plusDays(1).atStartOfDay(), submittedAt).toMinutes();
        long daysLate = minutesLate <= 0 ? 0 : (minutesLate + MINUTES_PER_DAY - 1) / MINUTES_PER_DAY;
        return BigDecimal.valueOf(Math.min(daysLate, MAX_PENALTY_DAYS)).multiply(PENALTY_PER_DAY);
    }
}
