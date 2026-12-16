package hei.school.web.dto;

import java.time.LocalDateTime;

import hei.school.domain.ExerciseStart;

/**
 * The body returned by the start of a timed exercise.
 */
public record ExerciseStartResponse(
        long exerciseId,
        long studentId,
        LocalDateTime startedAt,
        int durationMinutes,
        LocalDateTime endsAt) {

    public static ExerciseStartResponse from(ExerciseStart start) {
        return new ExerciseStartResponse(
                start.exerciseId(),
                start.studentId(),
                start.startedAt(),
                start.durationMinutes(),
                start.endsAt());
    }
}
