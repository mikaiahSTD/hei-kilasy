package hei.school.web.dto;

import java.time.LocalDateTime;

/**
 * The body returned by the start of a timed exercise.
 */
public record ExerciseStartResponse(
        long exerciseId,
        long studentId,
        LocalDateTime startedAt,
        int durationMinutes,
        LocalDateTime endsAt) {
}
