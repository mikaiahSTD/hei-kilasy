package hei.school.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import hei.school.domain.DuplicateSubmissionException;
import hei.school.domain.Exercise;
import hei.school.domain.ExerciseNotFoundException;
import hei.school.domain.ExerciseNotStartedException;
import hei.school.domain.ExerciseTimeExpiredException;
import hei.school.domain.Grades;
import hei.school.domain.InvalidRequestException;
import hei.school.domain.Lateness;
import hei.school.domain.StudentNotFoundException;
import hei.school.domain.Submission;
import hei.school.domain.SubmissionNotFoundException;
import hei.school.domain.SubmissionReceipt;
import hei.school.domain.SubmissionReview;
import hei.school.domain.SubmissionWithExercise;
import hei.school.persistence.JdbcExerciseRepository;
import hei.school.persistence.JdbcStudentRepository;
import hei.school.persistence.JdbcSubmissionRepository;

import org.springframework.stereotype.Service;

/**
 * The submission rules of the students.
 *
 * <p>Submitting means: check the request, check that the student may submit, record the
 * submission and say whether it is late. Reading a submission means: give the teacher the work of
 * the student with its grade.
 */
@Service
public class SubmissionService {

    private static final String GITHUB_URL_PREFIX = "https://github.com/";

    private final JdbcExerciseRepository exerciseRepository;
    private final JdbcStudentRepository studentRepository;
    private final JdbcSubmissionRepository submissionRepository;

    public SubmissionService(JdbcExerciseRepository exerciseRepository, JdbcStudentRepository studentRepository,
                             JdbcSubmissionRepository submissionRepository) {
        this.exerciseRepository = exerciseRepository;
        this.studentRepository = studentRepository;
        this.submissionRepository = submissionRepository;
    }

    /**
     * Records the submission of a student on an exercise.
     *
     * @param exerciseId the exercise the student submits
     * @param studentId the student who submits
     * @param content the code of the student
     * @param repoUrl the link to the repository of the student
     * @return the receipt of the submission
     * @throws InvalidRequestException when the request does not carry a student, a code or a link
     * @throws ExerciseNotFoundException when the exercise does not exist
     * @throws StudentNotFoundException when the student does not exist
     * @throws DuplicateSubmissionException when the student already submitted this exercise
     * @throws ExerciseNotStartedException when the timed exercise was not started yet
     * @throws ExerciseTimeExpiredException when the time allowed for the timed exercise is over
     */
    public SubmissionReceipt submit(long exerciseId, Long studentId, String content, String repoUrl) {
        if (studentId == null) {
            throw new InvalidRequestException("studentId est obligatoire");
        }
        if (isBlank(content) && isBlank(repoUrl)) {
            throw new InvalidRequestException("Il faut du code ou un lien vers un dépôt GitHub");
        }
        if (!isBlank(repoUrl) && !repoUrl.startsWith(GITHUB_URL_PREFIX)) {
            throw new InvalidRequestException("Le lien doit pointer vers GitHub");
        }

        Exercise exercise = exerciseRepository.findById(exerciseId)
                .orElseThrow(() -> new ExerciseNotFoundException(exerciseId));
        if (!studentRepository.existsById(studentId)) {
            throw new StudentNotFoundException(studentId);
        }
        if (submissionRepository.existsFor(exerciseId, studentId)) {
            throw new DuplicateSubmissionException();
        }

        LocalDateTime submittedAt = LocalDateTime.now();
        checkCountdown(exercise, studentId, submittedAt);
        boolean late = Lateness.isLate(exercise.deadline(), submittedAt);

        long submissionId = submissionRepository.insert(exerciseId, studentId, content, repoUrl, submittedAt);
        return new SubmissionReceipt(submissionId, submittedAt, late);
    }

    /**
     * Reads a submission with the grade it has, if it has one.
     *
     * @param submissionId the submission to read
     * @return the submission, its exercise and its grade
     * @throws SubmissionNotFoundException when the submission does not exist
     */
    public SubmissionReview read(long submissionId) {
        SubmissionWithExercise work = submissionRepository.findById(submissionId)
                .orElseThrow(() -> new SubmissionNotFoundException(submissionId));
        Submission submission = work.submission();
        Exercise exercise = work.exercise();

        return new SubmissionReview(
                submission,
                exercise,
                gradeOf(submission, exercise),
                Lateness.isLate(exercise.deadline(), submission.submittedAt()));
    }

    /** The grade of a graded submission, {@code null} when the submission is not graded yet. */
    private BigDecimal gradeOf(Submission submission, Exercise exercise) {
        if (submission.rawPoints() == null) {
            return null;
        }
        return Grades.applyPenalty(
                Grades.gradeOutOf20(submission.rawPoints(), exercise.maxPoints()),
                Lateness.penaltyRate(exercise.deadline(), submission.submittedAt()));
    }

    private void checkCountdown(Exercise exercise, long studentId, LocalDateTime submittedAt) {
        Integer durationMinutes = exercise.durationMinutes();
        if (durationMinutes == null) {
            return;
        }
        Optional<LocalDateTime> startedAt = exerciseRepository.findStart(exercise.id(), studentId);
        if (startedAt.isEmpty()) {
            throw new ExerciseNotStartedException(exercise.id());
        }
        if (submittedAt.isAfter(startedAt.get().plusMinutes(durationMinutes))) {
            throw new ExerciseTimeExpiredException(durationMinutes, startedAt.get());
        }
    }

    private boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
