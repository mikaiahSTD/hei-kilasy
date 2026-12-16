package hei.school.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A submission, as the registrar's office needs it for the grades export.
 *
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
        BigDecimal rawPoints,
        BigDecimal maxPoints) {
}
