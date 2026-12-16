package hei.school.service;

import java.time.LocalDateTime;
import java.util.Optional;

import hei.school.domain.SubmissionWithExercise;

/**
 * This interface is the part of the storage the submission rules need: the work of a student,
 * the fact that it does not exist twice, and the recording of a new one.
 */
public interface Submissions {

    /**
     * Tells whether a student already submitted an exercise.
     */
    boolean existsFor(long exerciseId, long studentId);

    /**
     * Records a submission and gives its identifier.
     *
     * @param content the code of the student
     * @param repoUrl the link to the repository of the student
     * @return the identifier of the recorded submission
     */
    long insert(long exerciseId, long studentId, String content, String repoUrl, LocalDateTime submittedAt);

    /**
     * @return the submission, empty when it does not exist
     */
    Optional<SubmissionWithExercise> findById(long submissionId);
}
