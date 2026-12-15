package hei.school.persistence;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import hei.school.domain.Exercise;
import hei.school.domain.Student;
import hei.school.domain.Submission;
import hei.school.domain.SubmissionToGrade;
import hei.school.domain.SubmissionWithExercise;
import hei.school.service.GradeableSubmissions;
import hei.school.service.Submissions;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The submissions of the students, as the database holds them.
 *
 * <p>This repository is the only place that knows the columns of the {@code submission} table.
 */
@Repository
public class JdbcSubmissionRepository implements GradeableSubmissions, Submissions {

    private static final String FIND_TO_GRADE = """
            SELECT s.id AS submission_id, s.exercise_id, s.student_id, s.content, s.repo_url,
                   s.submitted_at, s.raw_points, s.feedback,
                   e.teacher_id, e.title, e.description, e.max_points, e.deadline, e.duration_minutes,
                   st.reference, st.full_name, st.email, st.phone, st.cohort
            FROM submission s
            JOIN exercise e ON e.id = s.exercise_id
            JOIN student st ON st.id = s.student_id
            WHERE s.id = ?
            """;

    private static final String FIND_BY_ID = """
            SELECT s.id AS submission_id, s.exercise_id, s.student_id, s.content, s.repo_url,
                   s.submitted_at, s.raw_points, s.feedback,
                   e.teacher_id, e.title, e.description, e.max_points, e.deadline, e.duration_minutes
            FROM submission s
            JOIN exercise e ON e.id = s.exercise_id
            WHERE s.id = ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public JdbcSubmissionRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Reads the submission a teacher has to grade, with its exercise and its student.
     *
     * @param submissionId the submission to read
     * @return the submission, empty when it does not exist
     */
    @Override
    public Optional<SubmissionToGrade> findToGrade(long submissionId) {
        List<SubmissionToGrade> submissions = jdbcTemplate.query(FIND_TO_GRADE, (resultSet, rowNumber) ->
                new SubmissionToGrade(
                        submissionOf(resultSet),
                        exerciseOf(resultSet),
                        studentOf(resultSet)),
                submissionId);
        return submissions.stream().findFirst();
    }

    /**
     * Reads a submission with its exercise.
     *
     * @param submissionId the submission to read
     * @return the submission, empty when it does not exist
     */
    @Override
    public Optional<SubmissionWithExercise> findById(long submissionId) {
        List<SubmissionWithExercise> submissions = jdbcTemplate.query(FIND_BY_ID, (resultSet, rowNumber) ->
                new SubmissionWithExercise(submissionOf(resultSet), exerciseOf(resultSet)),
                submissionId);
        return submissions.stream().findFirst();
    }

    /**
     * Tells whether a student already submitted an exercise.
     *
     * @param exerciseId the exercise
     * @param studentId the student
     * @return {@code true} when the student already submitted this exercise
     */
    @Override
    public boolean existsFor(long exerciseId, long studentId) {
        Integer submissions = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM submission WHERE exercise_id = ? AND student_id = ?", Integer.class,
                exerciseId, studentId);
        return submissions != null && submissions > 0;
    }

    /**
     * Saves the points and the comment of the teacher on a submission.
     *
     * @param submissionId the graded submission
     * @param points the points given by the teacher
     * @param feedback the comment of the teacher
     */
    @Override
    public void saveGrade(long submissionId, BigDecimal points, String feedback) {
        jdbcTemplate.update("UPDATE submission SET raw_points = ?, feedback = ?, graded_at = now() WHERE id = ?",
                points, feedback, submissionId);
    }

    /**
     * Records a submission and gives its identifier.
     *
     * @param exerciseId the exercise the student submits
     * @param studentId the student who submits
     * @param content the code of the student
     * @param repoUrl the link to the repository of the student
     * @param submittedAt the moment of the submission
     * @return the identifier of the recorded submission
     */
    @Override
    public long insert(long exerciseId, long studentId, String content, String repoUrl, LocalDateTime submittedAt) {
        Long submissionId = jdbcTemplate.queryForObject(
                "INSERT INTO submission (exercise_id, student_id, content, repo_url, submitted_at) "
                        + "VALUES (?, ?, ?, ?, ?) RETURNING id",
                Long.class, exerciseId, studentId, content, repoUrl, java.sql.Timestamp.valueOf(submittedAt));
        if (submissionId == null) {
            throw new IllegalStateException("L'insertion de la soumission n'a pas rendu d'identifiant");
        }
        return submissionId;
    }

    private Submission submissionOf(java.sql.ResultSet resultSet) throws java.sql.SQLException {
        return new Submission(
                resultSet.getLong("submission_id"),
                resultSet.getLong("exercise_id"),
                resultSet.getLong("student_id"),
                resultSet.getString("content"),
                resultSet.getString("repo_url"),
                resultSet.getTimestamp("submitted_at").toLocalDateTime(),
                resultSet.getBigDecimal("raw_points"),
                resultSet.getString("feedback"));
    }

    private Exercise exerciseOf(java.sql.ResultSet resultSet) throws java.sql.SQLException {
        return new Exercise(
                resultSet.getLong("exercise_id"),
                resultSet.getLong("teacher_id"),
                resultSet.getString("title"),
                resultSet.getString("description"),
                resultSet.getBigDecimal("max_points"),
                resultSet.getDate("deadline") == null ? null : resultSet.getDate("deadline").toLocalDate(),
                resultSet.getObject("duration_minutes", Integer.class));
    }

    private Student studentOf(java.sql.ResultSet resultSet) throws java.sql.SQLException {
        return new Student(
                resultSet.getLong("student_id"),
                resultSet.getString("reference"),
                resultSet.getString("full_name"),
                resultSet.getString("email"),
                resultSet.getString("phone"),
                resultSet.getString("cohort"));
    }
}
