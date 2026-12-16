package hei.school.web.dto;

import java.time.LocalDateTime;

/**
 * The body returned by the submission of an exercise.
 */
public record SubmissionResponse(Long id, LocalDateTime submittedAt, boolean late, String message) {
}
