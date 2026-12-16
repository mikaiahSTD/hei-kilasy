package hei.school.service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import hei.school.domain.Exercise;
import hei.school.domain.Submission;
import hei.school.domain.SubmissionWithExercise;

/**
 * The submissions of the students, kept in memory instead of in the database.
 *
 * <p>It replaces the submission storage in the tests of the business rules.
 */
final class FakeSubmissions implements Submissions {

    private final Map<Long, SubmissionWithExercise> submissions = new HashMap<>();
    private final Map<Long, Exercise> exercises = new HashMap<>();
    private final Set<String> submittedExercises = new HashSet<>();
    private long nextSubmissionId = 200;

    void give(Exercise exercise) {
        exercises.put(exercise.id(), exercise);
    }

    void give(SubmissionWithExercise work) {
        submissions.put(work.submission().id(), work);
        remember(work.submission());
    }

    @Override
    public boolean existsFor(long exerciseId, long studentId) {
        return submittedExercises.contains(key(exerciseId, studentId));
    }

    @Override
    public long recordSubmission(long exerciseId, long studentId, String content, String repoUrl,
                                 LocalDateTime submittedAt) {
        long submissionId = nextSubmissionId++;
        Exercise exercise = exercises.get(exerciseId);
        Submission submission =
                new Submission(submissionId, exerciseId, studentId, content, repoUrl, submittedAt, null, null);
        submissions.put(submissionId, new SubmissionWithExercise(submission, exercise));
        remember(submission);
        return submissionId;
    }

    @Override
    public Optional<SubmissionWithExercise> findById(long submissionId) {
        return Optional.ofNullable(submissions.get(submissionId));
    }

    private void remember(Submission submission) {
        submittedExercises.add(key(submission.exerciseId(), submission.studentId()));
    }

    private String key(long exerciseId, long studentId) {
        return exerciseId + "/" + studentId;
    }
}
