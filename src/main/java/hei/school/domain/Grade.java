package hei.school.domain;

import java.math.BigDecimal;

/**
 * The grade published for a submission.
 *
 * @param submissionId the identifier of the graded submission
 * @param exerciseTitle the title of the exercise
 * @param rawPoints the points given by the teacher, on the scale of the exercise
 * @param maxPoints the scale of the exercise
 * @param gradeOutOf20 the grade of the student, out of 20 and penalized when the submission is late
 * @param late whether the submission was sent after the deadline
 * @param feedback the comment of the teacher
 */
public record Grade(
        long submissionId,
        String exerciseTitle,
        BigDecimal rawPoints,
        BigDecimal maxPoints,
        BigDecimal gradeOutOf20,
        boolean late,
        String feedback) {
}
