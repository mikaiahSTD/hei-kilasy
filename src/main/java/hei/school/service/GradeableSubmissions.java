package hei.school.service;

import java.math.BigDecimal;
import java.util.Optional;

import hei.school.domain.SubmissionToGrade;

/**
 * This interface is the part of the storage the grading needs: read the submission with its
 * exercise and its student, then save the points of the teacher.
 */
public interface GradeableSubmissions {

    /**
     * @return the submission, empty when it does not exist
     */
    Optional<SubmissionToGrade> findToGrade(long submissionId);

    void saveGrade(long submissionId, BigDecimal points, String feedback);
}
