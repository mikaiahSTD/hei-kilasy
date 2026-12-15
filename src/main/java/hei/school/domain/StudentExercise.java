package hei.school.domain;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * What a student did with one exercise of the school.
 *
 * @param exercise the exercise
 * @param submission the work of the student, empty when the student did not submit
 * @param startedAt the moment the student started the exercise, empty when it was never started
 */
public record StudentExercise(
        Exercise exercise,
        Optional<Submission> submission,
        Optional<LocalDateTime> startedAt) {
}
