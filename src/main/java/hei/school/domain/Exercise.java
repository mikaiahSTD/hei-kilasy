package hei.school.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * @param maxPoints the scale of the exercise, the points are counted on it
 * @param deadline the day after which a submission is late, {@code null} when the exercise has none
 * @param durationMinutes the duration of a timed exercise, {@code null} when the exercise is not timed
 */
public record Exercise(
        long id,
        long teacherId,
        String title,
        String description,
        BigDecimal maxPoints,
        LocalDate deadline,
        Integer durationMinutes) {

    public FixedDeadline window() {
        return new FixedDeadline(deadline);
    }
}
