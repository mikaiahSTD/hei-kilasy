package hei.school.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/**
 * The body of the creation of an exercise.
 *
 * @param title the title of the exercise, mandatory
 * @param description the description of the exercise
 * @param deadline the deadline, written as AAAA-MM-JJ
 * @param durationMinutes the duration of a timed exercise, in minutes
 * @param maxPoints the scale of the exercise, 20 by default
 * @param teacherId the teacher who owns the exercise
 */
public record ExerciseRequest(
        @NotBlank(message = "Le titre est obligatoire") String title,
        String description,
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "L'échéance doit être au format AAAA-MM-JJ")
        String deadline,
        @Positive(message = "La durée doit être positive") Integer durationMinutes,
        @Positive(message = "Le barème doit être positif") Double maxPoints,
        Long teacherId) {
}
