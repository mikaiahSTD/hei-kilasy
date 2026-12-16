package hei.school.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * @param content the code of the student
 * @param repoUrl the link to the repository of the student
 * @param rawPoints the points given by the teacher, {@code null} when the submission is not graded yet
 */
public record Submission(
        long id,
        long exerciseId,
        long studentId,
        String content,
        String repoUrl,
        LocalDateTime submittedAt,
        BigDecimal rawPoints,
        String feedback) {
}
