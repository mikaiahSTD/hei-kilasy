package hei.school.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A graded submission, as the registrar's office needs it for the grades export.
 *
 * @param reference the school reference of the student
 * @param studentName the name of the student
 * @param email the email of the student
 * @param cohort the promotion of the student
 * @param exerciseTitle the title of the exercise
 * @param deadline the deadline of the exercise
 * @param submittedAt the moment of the submission
 * @param late whether the submission was sent after the deadline
 * @param rawPoints the points given by the teacher, {@code null} when the submission is not graded yet
 * @param maxPoints the scale of the exercise
 */
public record ExportedGrade(
        String reference,
        String studentName,
        String email,
        String cohort,
        String exerciseTitle,
        LocalDate deadline,
        LocalDateTime submittedAt,
        boolean late,
        BigDecimal rawPoints,
        BigDecimal maxPoints) {
}
