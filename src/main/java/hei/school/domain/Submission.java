package hei.school.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * The work of a student on an exercise.
 *
 * @param id the identifier of the submission
 * @param exerciseId the identifier of the exercise
 * @param studentId the identifier of the student
 * @param content the code of the student
 * @param repoUrl the link to the repository of the student
 * @param submittedAt the moment of the submission
 * @param rawPoints the points given by the teacher, {@code null} when the submission is not graded yet
 * @param feedback the comment of the teacher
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
