package hei.school.web.dto;

import java.time.LocalDate;

/**
 * The body of an exercise, as the API publishes it.
 */
public record ExerciseResponse(
        Long id,
        Long teacherId,
        String title,
        String description,
        double maxPoints,
        LocalDate deadline,
        Integer durationMinutes) {
}
