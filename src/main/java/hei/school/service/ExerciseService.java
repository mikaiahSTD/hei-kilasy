package hei.school.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;

import hei.school.domain.Exercise;
import hei.school.domain.ExerciseNotFoundException;
import hei.school.domain.ExerciseNotTimedException;
import hei.school.domain.ExerciseStart;
import hei.school.domain.InvalidRequestException;
import hei.school.domain.StudentNotFoundException;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * The exercise rules of the school.
 *
 * <p>A teacher publishes the exercises and a student starts the timed ones. The countdown of a
 * timed exercise is kept by the service: starting it twice keeps the first start.
 */
@Service
public class ExerciseService {

    private static final double DEFAULT_MAX_POINTS = 20;
    private static final long DEFAULT_TEACHER_ID = 1;

    private static final String FIND_EXERCISES = """
            SELECT id, teacher_id, title, description, max_points, deadline, duration_minutes
            FROM exercise
            ORDER BY deadline
            """;

    private static final String FIND_EXERCISE = """
            SELECT id, teacher_id, title, description, max_points, deadline, duration_minutes
            FROM exercise
            WHERE id = ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public ExerciseService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Lists the exercises of the school, the closest deadline first.
     *
     * @return the exercises
     */
    public List<Exercise> list() {
        return jdbcTemplate.query(FIND_EXERCISES, (resultSet, rowNumber) -> exerciseOf(resultSet));
    }

    /**
     * Reads an exercise.
     *
     * @param exerciseId the exercise to read
     * @return the exercise
     * @throws ExerciseNotFoundException when the exercise does not exist
     */
    public Exercise read(long exerciseId) {
        return findExerciseOrFail(exerciseId);
    }

    /**
     * Publishes an exercise.
     *
     * @param title the title of the exercise, mandatory
     * @param description the description of the exercise
     * @param deadline the deadline, written as AAAA-MM-JJ
     * @param durationMinutes the duration of a timed exercise, in minutes
     * @param maxPoints the scale of the exercise, 20 by default
     * @param teacherId the teacher who owns the exercise
     * @return the published exercise
     * @throws InvalidRequestException when the exercise is not complete or not valid
     */
    public Exercise create(String title, String description, String deadline, Integer durationMinutes,
                           Double maxPoints, Long teacherId) {
        if (title == null || title.trim().isEmpty()) {
            throw new InvalidRequestException("Le titre est obligatoire");
        }
        if (deadline == null && durationMinutes == null) {
            throw new InvalidRequestException(
                    "Il faut une échéance (format AAAA-MM-JJ), une durée en minutes, ou les deux");
        }
        LocalDate parsedDeadline = parseDeadline(deadline);
        if (durationMinutes != null && durationMinutes <= 0) {
            throw new InvalidRequestException("La durée doit être positive");
        }
        BigDecimal scale = maxPoints == null ? BigDecimal.valueOf(DEFAULT_MAX_POINTS) : BigDecimal.valueOf(maxPoints);
        if (scale.signum() <= 0) {
            throw new InvalidRequestException("Le barème doit être positif");
        }
        // TODO: get the logged-in teacher once authentication exists
        long owner = teacherId == null ? DEFAULT_TEACHER_ID : teacherId;

        long exerciseId = insertExercise(owner, title, description, scale, parsedDeadline, durationMinutes);
        return new Exercise(exerciseId, owner, title, description, scale, parsedDeadline, durationMinutes);
    }

    /**
     * Starts a timed exercise for a student.
     *
     * <p>Starting an exercise that is already started keeps the first start.
     *
     * @param exerciseId the timed exercise
     * @param studentId the student who starts it
     * @return the countdown of the exercise
     * @throws InvalidRequestException when the request does not carry a student
     * @throws ExerciseNotFoundException when the exercise does not exist
     * @throws ExerciseNotTimedException when the exercise has no countdown
     * @throws StudentNotFoundException when the student does not exist
     */
    public ExerciseStart start(long exerciseId, Long studentId) {
        if (studentId == null) {
            throw new InvalidRequestException("studentId est obligatoire");
        }
        Exercise exercise = findExerciseOrFail(exerciseId);
        Integer durationMinutes = exercise.durationMinutes();
        if (durationMinutes == null) {
            throw new ExerciseNotTimedException(exerciseId);
        }
        findStudentOrFail(studentId);

        Optional<LocalDateTime> firstStart = findStart(exerciseId, studentId);
        if (firstStart.isPresent()) {
            return new ExerciseStart(exerciseId, studentId, firstStart.get(), durationMinutes,
                    firstStart.get().plusMinutes(durationMinutes), false);
        }

        LocalDateTime startedAt = LocalDateTime.now();
        recordStart(exerciseId, studentId, startedAt);
        return new ExerciseStart(exerciseId, studentId, startedAt, durationMinutes,
                startedAt.plusMinutes(durationMinutes), true);
    }

    private LocalDate parseDeadline(String deadline) {
        if (deadline == null) {
            return null;
        }
        LocalDate parsedDeadline;
        try {
            parsedDeadline = LocalDate.parse(deadline);
        } catch (DateTimeParseException malformedDeadline) {
            throw new InvalidRequestException("L'échéance doit être au format AAAA-MM-JJ");
        }
        if (parsedDeadline.isBefore(LocalDate.now())) {
            throw new InvalidRequestException("L'échéance doit être dans le futur");
        }
        return parsedDeadline;
    }

    private Exercise findExerciseOrFail(long exerciseId) {
        List<Exercise> exercises = jdbcTemplate.query(FIND_EXERCISE, (resultSet, rowNumber) -> exerciseOf(resultSet),
                exerciseId);
        if (exercises.isEmpty()) {
            throw new ExerciseNotFoundException(exerciseId);
        }
        return exercises.get(0);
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

    private void findStudentOrFail(long studentId) {
        Integer students = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM student WHERE id = ?", Integer.class, studentId);
        if (students == null || students == 0) {
            throw new StudentNotFoundException(studentId);
        }
    }

    private Optional<LocalDateTime> findStart(long exerciseId, long studentId) {
        List<LocalDateTime> starts = jdbcTemplate.query(
                "SELECT started_at FROM exercise_start WHERE exercise_id = ? AND student_id = ?",
                (resultSet, rowNumber) -> resultSet.getTimestamp("started_at").toLocalDateTime(),
                exerciseId, studentId);
        return starts.stream().findFirst();
    }

    private long insertExercise(long teacherId, String title, String description, BigDecimal maxPoints,
                                LocalDate deadline, Integer durationMinutes) {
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

    private void recordStart(long exerciseId, long studentId, LocalDateTime startedAt) {
        jdbcTemplate.update("INSERT INTO exercise_start (exercise_id, student_id, started_at) VALUES (?, ?, ?)",
                exerciseId, studentId, java.sql.Timestamp.valueOf(startedAt));
    }
}
