package hei.school.service;

import java.math.BigDecimal;
import java.util.Optional;

import hei.school.domain.SubmissionToGrade;

/**
 * The submissions a teacher can grade.
 *
 * <p>This interface is the part of the storage the grading needs: read the submission with its
 * exercise and its student, then save the points of the teacher.
 */
public interface GradeableSubmissions {

    /**
     * Reads the submission a teacher has to grade.
     *
     * @param submissionId the submission to read
     * @return the submission, empty when it does not exist
     */
    Optional<SubmissionToGrade> findToGrade(long submissionId);

    /**
     * Saves the points and the comment of the teacher on a submission.
     *
     * @param submissionId the graded submission
     * @param points the points given by the teacher
     * @param feedback the comment of the teacher
     */
    void saveGrade(long submissionId, BigDecimal points, String feedback);
}
