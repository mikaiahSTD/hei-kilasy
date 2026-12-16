package hei.school.domain;

import java.time.LocalDateTime;

/**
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
