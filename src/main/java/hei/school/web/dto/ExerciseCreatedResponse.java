package hei.school.web.dto;

import java.time.LocalDate;

/**
 * The body returned by the creation of an exercise.
 */
public record ExerciseCreatedResponse(
        Long id,
        String title,
        double maxPoints,
        LocalDate deadline,
        Integer durationMinutes) {
}
