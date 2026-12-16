package hei.school.web.dto;

import jakarta.validation.constraints.NotNull;

/**
 * @param content the code of the student
 * @param repoUrl the link to the repository of the student
 */
public record SubmissionRequest(
        @NotNull(message = "studentId est obligatoire") Long studentId,
        String content,
        String repoUrl) {
}
