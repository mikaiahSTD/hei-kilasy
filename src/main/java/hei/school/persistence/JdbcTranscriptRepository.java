package hei.school.persistence;

import java.util.List;
import java.util.Optional;

import hei.school.domain.Exercise;
import hei.school.domain.StudentExercise;
import hei.school.domain.Submission;
import hei.school.service.StudentSubmissions;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * What the students did with the exercises of the school, as the database holds it.
 *
 * <p>This repository is the only place that knows the columns of the {@code submission} and
 * {@code exercise_start} tables it joins with the {@code exercise} table.
 */
@Repository
public class JdbcTranscriptRepository implements StudentSubmissions {

    private static final String FIND_EXERCISES_OF_STUDENT = """
            SELECT e.id, e.teacher_id, e.title, e.description, e.max_points, e.deadline, e.duration_minutes,
                   s.id AS submission_id, s.exercise_id, s.student_id, s.content, s.repo_url,
                   s.submitted_at, s.raw_points, s.feedback,
                   es.started_at
            FROM exercise e
            LEFT JOIN submission s ON s.exercise_id = e.id AND s.student_id = ?
            LEFT JOIN exercise_start es ON es.exercise_id = e.id AND es.student_id = ?
            ORDER BY e.deadline
            """;

    private final JdbcTemplate jdbcTemplate;

    public JdbcTranscriptRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Lists the exercises of the school with what the student did with them.
     *
     * @param studentId the student whose exercises are listed
     * @return one entry per exercise of the school
     */
    @Override
    public List<StudentExercise> findByStudent(long studentId) {
        return jdbcTemplate.query(FIND_EXERCISES_OF_STUDENT, (resultSet, rowNumber) -> {
            Exercise exercise = new Exercise(
                    resultSet.getLong("id"),
                    resultSet.getLong("teacher_id"),
                    resultSet.getString("title"),
                    resultSet.getString("description"),
                    resultSet.getBigDecimal("max_points"),
                    resultSet.getDate("deadline") == null ? null : resultSet.getDate("deadline").toLocalDate(),
                    resultSet.getObject("duration_minutes", Integer.class));

            Optional<Submission> submission = resultSet.getObject("submission_id", Long.class) == null
                    ? Optional.empty()
                    : Optional.of(new Submission(
                            resultSet.getLong("submission_id"),
                            resultSet.getLong("exercise_id"),
                            resultSet.getLong("student_id"),
                            resultSet.getString("content"),
                            resultSet.getString("repo_url"),
                            resultSet.getTimestamp("submitted_at").toLocalDateTime(),
                            resultSet.getBigDecimal("raw_points"),
                            resultSet.getString("feedback")));

            Optional<java.time.LocalDateTime> startedAt = resultSet.getTimestamp("started_at") == null
                    ? Optional.empty()
                    : Optional.of(resultSet.getTimestamp("started_at").toLocalDateTime());

            return new StudentExercise(exercise, submission, startedAt);
        }, studentId, studentId);
    }
}
