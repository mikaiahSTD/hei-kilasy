package hei.school.web.dto;

import java.time.LocalDate;

import hei.school.domain.Exercise;

/**
 * The body returned by the creation of an exercise.
 */
public record ExerciseCreatedResponse(
        Long id,
        String title,
        double maxPoints,
        LocalDate deadline,
        Integer durationMinutes) {

    public static ExerciseCreatedResponse from(Exercise exercise) {
        return new ExerciseCreatedResponse(
                exercise.id(),
                exercise.title(),
                exercise.maxPoints().doubleValue(),
                exercise.deadline(),
                exercise.durationMinutes());
    }
}
