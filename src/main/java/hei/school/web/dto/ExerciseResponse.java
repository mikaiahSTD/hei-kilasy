package hei.school.web.dto;

import java.time.LocalDate;

import hei.school.domain.Exercise;

public record ExerciseResponse(
        Long id,
        Long teacherId,
        String title,
        String description,
        double maxPoints,
        LocalDate deadline,
        Integer durationMinutes) {

    public static ExerciseResponse from(Exercise exercise) {
        return new ExerciseResponse(
                exercise.id(),
                exercise.teacherId(),
                exercise.title(),
                exercise.description(),
                exercise.maxPoints().doubleValue(),
                exercise.deadline(),
                exercise.durationMinutes());
    }
}
