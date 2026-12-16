package hei.school.web.dto;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The body returned by the reading of a submission.
 *
 * <p>The fields of the grade are absent from the JSON when the submission is not graded yet.
 */
public record SubmissionDetails(
        Long id,
        String exercise,
        Long studentId,
        String content,
        String repoUrl,
        LocalDateTime submittedAt,
        boolean late,
        @JsonInclude(JsonInclude.Include.NON_NULL) Double rawPoints,
        @JsonInclude(JsonInclude.Include.NON_NULL) Double grade,
        @JsonInclude(JsonInclude.Include.NON_NULL) String feedback) {
}
