package hei.school.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * An exercise published by a teacher.
 *
 * @param id the identifier of the exercise
 * @param teacherId the identifier of the teacher who owns the exercise
 * @param title the title of the exercise
 * @param description the description of the exercise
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

    /**
     * The window during which the students may submit this exercise.
     *
     * @return the window that closes on the day of the deadline
     */
    public FixedDeadline window() {
        return new FixedDeadline(deadline);
    }
}
