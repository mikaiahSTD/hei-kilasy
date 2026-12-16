package hei.school.web.dto;

import jakarta.validation.constraints.NotNull;

public record ExerciseStartRequest(
        @NotNull(message = "studentId est obligatoire") Long studentId) {
}
