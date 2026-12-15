package hei.school.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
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

import org.springframework.jdbc.core.JdbcTemplate;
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

    private static final String FIND_EXERCISE = """
            SELECT id, teacher_id, title, description, max_points, deadline, duration_minutes
            FROM exercise
            WHERE id = ?
            """;

    private static final String FIND_SUBMISSION = """
            SELECT s.id AS submission_id, s.exercise_id, s.student_id, s.content, s.repo_url,
                   s.submitted_at, s.raw_points, s.feedback,
                   e.teacher_id, e.title, e.description, e.max_points, e.deadline, e.duration_minutes
            FROM submission s
            JOIN exercise e ON e.id = s.exercise_id
            WHERE s.id = ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public SubmissionService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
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

        Exercise exercise = findExerciseOrFail(exerciseId);
        findStudentOrFail(studentId);
        if (hasAlreadySubmitted(exerciseId, studentId)) {
            throw new DuplicateSubmissionException();
        }

        LocalDateTime submittedAt = LocalDateTime.now();
        checkCountdown(exercise, studentId, submittedAt);
        boolean late = Lateness.isLate(exercise.deadline(), submittedAt);

        long submissionId = recordSubmission(exerciseId, studentId, content, repoUrl, submittedAt);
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
        List<SubmissionReview> submissions = jdbcTemplate.query(FIND_SUBMISSION,
                (resultSet, rowNumber) -> {
                    Submission submission = new Submission(
                            resultSet.getLong("submission_id"),
                            resultSet.getLong("exercise_id"),
                            resultSet.getLong("student_id"),
                            resultSet.getString("content"),
                            resultSet.getString("repo_url"),
                            resultSet.getTimestamp("submitted_at").toLocalDateTime(),
                            resultSet.getBigDecimal("raw_points"),
                            resultSet.getString("feedback"));
                    Exercise exercise = new Exercise(
                            resultSet.getLong("exercise_id"),
                            resultSet.getLong("teacher_id"),
                            resultSet.getString("title"),
                            resultSet.getString("description"),
                            resultSet.getBigDecimal("max_points"),
                            resultSet.getDate("deadline") == null ? null : resultSet.getDate("deadline").toLocalDate(),
                            resultSet.getObject("duration_minutes", Integer.class));
                    return new SubmissionReview(submission, exercise, gradeOf(submission, exercise),
                            Lateness.isLate(exercise.deadline(), submission.submittedAt()));
                },
                submissionId);
        if (submissions.isEmpty()) {
            throw new SubmissionNotFoundException(submissionId);
        }
        return submissions.get(0);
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

    private Exercise findExerciseOrFail(long exerciseId) {
        List<Exercise> exercises = jdbcTemplate.query(FIND_EXERCISE, (resultSet, rowNumber) -> new Exercise(
                resultSet.getLong("id"),
                resultSet.getLong("teacher_id"),
                resultSet.getString("title"),
                resultSet.getString("description"),
                resultSet.getBigDecimal("max_points"),
                resultSet.getDate("deadline") == null ? null : resultSet.getDate("deadline").toLocalDate(),
                resultSet.getObject("duration_minutes", Integer.class)),
                exerciseId);
        if (exercises.isEmpty()) {
            throw new ExerciseNotFoundException(exerciseId);
        }
        return exercises.get(0);
    }

    private void findStudentOrFail(long studentId) {
        Integer students = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM student WHERE id = ?", Integer.class, studentId);
        if (students == null || students == 0) {
            throw new StudentNotFoundException(studentId);
        }
    }

    private boolean hasAlreadySubmitted(long exerciseId, long studentId) {
        Integer existingSubmissions = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM submission WHERE exercise_id = ? AND student_id = ?", Integer.class,
                exerciseId, studentId);
        return existingSubmissions != null && existingSubmissions > 0;
    }

    private void checkCountdown(Exercise exercise, long studentId, LocalDateTime submittedAt) {
        Integer durationMinutes = exercise.durationMinutes();
        if (durationMinutes == null) {
            return;
        }
        Optional<LocalDateTime> startedAt = findStart(exercise.id(), studentId);
        if (startedAt.isEmpty()) {
            throw new ExerciseNotStartedException(exercise.id());
        }
        if (submittedAt.isAfter(startedAt.get().plusMinutes(durationMinutes))) {
            throw new ExerciseTimeExpiredException(durationMinutes, startedAt.get());
        }
    }

    private Optional<LocalDateTime> findStart(long exerciseId, long studentId) {
        List<LocalDateTime> starts = jdbcTemplate.query(
                "SELECT started_at FROM exercise_start WHERE exercise_id = ? AND student_id = ?",
                (resultSet, rowNumber) -> resultSet.getTimestamp("started_at").toLocalDateTime(),
                exerciseId, studentId);
        return starts.stream().findFirst();
    }

    private long recordSubmission(long exerciseId, long studentId, String content, String repoUrl,
                                  LocalDateTime submittedAt) {
        Long submissionId = jdbcTemplate.queryForObject(
                "INSERT INTO submission (exercise_id, student_id, content, repo_url, submitted_at) "
                        + "VALUES (?, ?, ?, ?, ?) RETURNING id",
                Long.class, exerciseId, studentId, content, repoUrl, java.sql.Timestamp.valueOf(submittedAt));
        if (submissionId == null) {
            throw new IllegalStateException("L'insertion de la soumission n'a pas rendu d'identifiant");
        }
        return submissionId;
    }

    private boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
