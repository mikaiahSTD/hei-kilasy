package hei.school.web.dto;

import jakarta.validation.constraints.NotNull;

/**
 * @param points the points given by the teacher, on the scale of the exercise
 * @param feedback the comment of the teacher
 */
public record GradeRequest(
        @NotNull(message = "points est obligatoire") Double points,
        String feedback) {
}
