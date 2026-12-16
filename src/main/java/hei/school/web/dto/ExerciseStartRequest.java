package hei.school.web.dto;

import jakarta.validation.constraints.NotNull;

/**
 * The body of the start of a timed exercise.
 */
public record ExerciseStartRequest(
        @NotNull(message = "studentId est obligatoire") Long studentId) {
}
