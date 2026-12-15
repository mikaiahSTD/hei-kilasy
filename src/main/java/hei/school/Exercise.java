package hei.school;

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
        Long id,
        Long teacherId,
        String title,
        String description,
        double maxPoints,
        LocalDate deadline,
        Integer durationMinutes) {
}
