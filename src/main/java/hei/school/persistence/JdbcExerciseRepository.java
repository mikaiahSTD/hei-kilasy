package hei.school.persistence;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import hei.school.domain.Exercise;
import hei.school.service.Exercises;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The exercises of the school and the countdowns of the students, as the database holds them.
 *
 * <p>This repository is the only place that knows the columns of the {@code exercise} and
 * {@code exercise_start} tables.
 */
@Repository
public class JdbcExerciseRepository implements Exercises {

    private static final String FIND_ALL = """
            SELECT id, teacher_id, title, description, max_points, deadline, duration_minutes
            FROM exercise
            ORDER BY deadline
            """;

    private static final String FIND_BY_ID = """
            SELECT id, teacher_id, title, description, max_points, deadline, duration_minutes
            FROM exercise
            WHERE id = ?
            """;

    private static final String FIND_START = """
            SELECT started_at
            FROM exercise_start
            WHERE exercise_id = ? AND student_id = ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public JdbcExerciseRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Lists the exercises of the school, the closest deadline first.
     *
     * @return the exercises
     */
    @Override
    public List<Exercise> findAll() {
        return jdbcTemplate.query(FIND_ALL, (resultSet, rowNumber) -> exerciseOf(resultSet));
    }

    /**
     * Reads an exercise.
     *
     * @param exerciseId the exercise to read
     * @return the exercise, empty when it does not exist
     */
    @Override
    public Optional<Exercise> findById(long exerciseId) {
        List<Exercise> exercises = jdbcTemplate.query(FIND_BY_ID, (resultSet, rowNumber) -> exerciseOf(resultSet),
                exerciseId);
        return exercises.stream().findFirst();
    }

    /**
     * Publishes an exercise and gives its identifier.
     *
     * @param teacherId the teacher who owns the exercise
     * @param title the title of the exercise
     * @param description the description of the exercise
     * @param maxPoints the scale of the exercise
     * @param deadline the deadline of the exercise
     * @param durationMinutes the duration of a timed exercise, in minutes
     * @return the identifier of the published exercise
     */
    @Override
    public long insert(long teacherId, String title, String description, BigDecimal maxPoints, LocalDate deadline,
                       Integer durationMinutes) {
        Long exerciseId = jdbcTemplate.queryForObject(
                "INSERT INTO exercise (teacher_id, title, description, max_points, deadline, duration_minutes) "
                        + "VALUES (?, ?, ?, ?, ?, ?) RETURNING id",
                Long.class, teacherId, title, description, maxPoints,
                deadline == null ? null : java.sql.Date.valueOf(deadline), durationMinutes);
        if (exerciseId == null) {
            throw new IllegalStateException("L'insertion de l'exercice n'a pas rendu d'identifiant");
        }
        return exerciseId;
    }

    /**
     * Reads the moment a student started a timed exercise.
     *
     * @param exerciseId the exercise
     * @param studentId the student
     * @return the moment of the start, empty when the student did not start the exercise
     */
    @Override
    public Optional<LocalDateTime> findStart(long exerciseId, long studentId) {
        List<LocalDateTime> starts = jdbcTemplate.query(FIND_START,
                (resultSet, rowNumber) -> resultSet.getTimestamp("started_at").toLocalDateTime(),
                exerciseId, studentId);
        return starts.stream().findFirst();
    }

    /**
     * Records the moment a student starts a timed exercise.
     *
     * @param exerciseId the exercise
     * @param studentId the student
     * @param startedAt the moment of the start
     */
    @Override
    public void recordStart(long exerciseId, long studentId, LocalDateTime startedAt) {
        jdbcTemplate.update("INSERT INTO exercise_start (exercise_id, student_id, started_at) VALUES (?, ?, ?)",
                exerciseId, studentId, java.sql.Timestamp.valueOf(startedAt));
    }

    private Exercise exerciseOf(java.sql.ResultSet resultSet) throws java.sql.SQLException {
        return new Exercise(
                resultSet.getLong("id"),
                resultSet.getLong("teacher_id"),
                resultSet.getString("title"),
                resultSet.getString("description"),
                resultSet.getBigDecimal("max_points"),
                resultSet.getDate("deadline") == null ? null : resultSet.getDate("deadline").toLocalDate(),
                resultSet.getObject("duration_minutes", Integer.class));
    }
}
