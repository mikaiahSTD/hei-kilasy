package hei.school.domain;

import java.math.BigDecimal;

/**
 * The submission of a student, with the exercise it belongs to and the grade it has.
 *
 * <p>This is what the teacher needs to read a submission before grading it.
 *
 * @param gradeOutOf20 the grade of the work, {@code null} when it is not graded yet
 * @param late whether the submission was sent after the deadline
 */
public record SubmissionReview(Submission submission, Exercise exercise, BigDecimal gradeOutOf20, boolean late) {

    public boolean isGraded() {
        return gradeOutOf20 != null;
    }
}
