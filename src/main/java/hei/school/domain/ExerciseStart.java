package hei.school.domain;

import java.time.LocalDateTime;

/**
 * The countdown of a timed exercise, given to the student when it starts.
 *
 * @param exerciseId the identifier of the exercise
 * @param studentId the identifier of the student
 * @param startedAt the moment the student started the exercise
 * @param durationMinutes the duration of the exercise, in minutes
 * @param endsAt the moment the student must have finished
 * @param newlyStarted whether the exercise was started by this very request
 */
public record ExerciseStart(
        long exerciseId,
        long studentId,
        LocalDateTime startedAt,
        int durationMinutes,
        LocalDateTime endsAt,
        boolean newlyStarted) {
}
