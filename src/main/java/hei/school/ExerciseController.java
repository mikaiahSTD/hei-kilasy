package hei.school;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ExerciseController {

    private static final Logger LOGGER = LoggerFactory.getLogger(ExerciseController.class);

    private static final double DEFAULT_MAX_POINTS = 20;
    private static final long DEFAULT_TEACHER_ID = 1;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * The body of the creation of an exercise.
     *
     * @param title the title of the exercise, mandatory
     * @param description the description of the exercise
     * @param deadline the deadline, written as AAAA-MM-JJ
     * @param durationMinutes the duration of a timed exercise, in minutes
     * @param maxPoints the scale of the exercise, 20 by default
     * @param teacherId the teacher who owns the exercise
     */
    public record ExerciseRequest(
            String title,
            String description,
            String deadline,
            Integer durationMinutes,
            Double maxPoints,
            Long teacherId) {
    }

    /**
     * The body returned by the creation of an exercise.
     */
    public record ExerciseCreatedResponse(
            Long id,
            String title,
            double maxPoints,
            LocalDate deadline,
            Integer durationMinutes) {
    }

    /**
     * The body of the start of a timed exercise.
     */
    public record ExerciseStartRequest(Long studentId) {
    }

    /**
     * The body returned by the start of a timed exercise.
     */
    public record ExerciseStartResponse(
            long exerciseId,
            long studentId,
            LocalDateTime startedAt,
            int durationMinutes,
            LocalDateTime endsAt) {
    }

    @GetMapping("/exercises")
    public List<Exercise> list() {
        return jdbcTemplate.query("SELECT * FROM exercise ORDER BY deadline", (resultSet, rowNumber) ->
                new Exercise(
                        resultSet.getLong("id"),
                        resultSet.getLong("teacher_id"),
                        resultSet.getString("title"),
                        resultSet.getString("description"),
                        resultSet.getDouble("max_points"),
                        resultSet.getDate("deadline") == null ? null : resultSet.getDate("deadline").toLocalDate(),
                        durationMinutesOf(resultSet)));
    }

    @GetMapping("/exercises/{id}")
    public ResponseEntity<?> get(@PathVariable long id) {
        List<Exercise> exercises = jdbcTemplate.query("SELECT * FROM exercise WHERE id = ?", (resultSet, rowNumber) ->
                new Exercise(
                        resultSet.getLong("id"),
                        resultSet.getLong("teacher_id"),
                        resultSet.getString("title"),
                        resultSet.getString("description"),
                        resultSet.getDouble("max_points"),
                        resultSet.getDate("deadline") == null ? null : resultSet.getDate("deadline").toLocalDate(),
                        durationMinutesOf(resultSet)),
                id);
        if (exercises.isEmpty()) {
            return ResponseEntity.status(404).body(new ErrorResponse("Exercice introuvable"));
        }
        return ResponseEntity.ok(exercises.get(0));
    }

    @PostMapping("/exercises")
    public ResponseEntity<?> create(@RequestBody ExerciseRequest request) {
        if (request.title() == null || request.title().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(new ErrorResponse("Le titre est obligatoire"));
        }
        if (request.deadline() == null && request.durationMinutes() == null) {
            return ResponseEntity.badRequest().body(new ErrorResponse(
                    "Il faut une échéance (format AAAA-MM-JJ), une durée en minutes, ou les deux"));
        }
        LocalDate deadline = null;
        if (request.deadline() != null) {
            try {
                deadline = LocalDate.parse(request.deadline());
            } catch (DateTimeParseException malformedDeadline) {
                return ResponseEntity.badRequest().body(new ErrorResponse("L'échéance doit être au format AAAA-MM-JJ"));
            }
            if (deadline.isBefore(LocalDate.now())) {
                return ResponseEntity.badRequest().body(new ErrorResponse("L'échéance doit être dans le futur"));
            }
        }
        Integer durationMinutes = request.durationMinutes();
        if (durationMinutes != null && durationMinutes <= 0) {
            return ResponseEntity.badRequest().body(new ErrorResponse("La durée doit être positive"));
        }
        double maxPoints = request.maxPoints() == null ? DEFAULT_MAX_POINTS : request.maxPoints();
        if (maxPoints <= 0) {
            return ResponseEntity.badRequest().body(new ErrorResponse("Le barème doit être positif"));
        }
        // TODO: get the logged-in teacher once authentication exists
        long teacherId = request.teacherId() == null ? DEFAULT_TEACHER_ID : request.teacherId();

        jdbcTemplate.update(
                "INSERT INTO exercise (teacher_id, title, description, max_points, deadline, duration_minutes) VALUES (?, ?, ?, ?, ?, ?)",
                teacherId, request.title(), request.description(), maxPoints,
                deadline == null ? null : java.sql.Date.valueOf(deadline), durationMinutes);
        Long exerciseId = jdbcTemplate.queryForObject("SELECT max(id) FROM exercise", Long.class);

        LOGGER.info("Nouvel exercice créé : {} (id {})", request.title(), exerciseId);
        return ResponseEntity.status(201).body(new ExerciseCreatedResponse(
                exerciseId, request.title(), maxPoints, deadline, durationMinutes));
    }

    @PostMapping("/exercises/{id}/start")
    public ResponseEntity<?> start(@PathVariable long id, @RequestBody ExerciseStartRequest request) {
        if (request.studentId() == null) {
            return ResponseEntity.badRequest().body(new ErrorResponse("studentId est obligatoire"));
        }
        long studentId = request.studentId();
        List<Map<String, Object>> exercises = jdbcTemplate.queryForList("SELECT * FROM exercise WHERE id = ?", id);
        if (exercises.isEmpty()) {
            return ResponseEntity.status(404).body(new ErrorResponse("Exercice introuvable"));
        }
        Integer durationMinutes = (Integer) exercises.get(0).get("duration_minutes");
        if (durationMinutes == null) {
            return ResponseEntity.badRequest().body(new ErrorResponse("Cet exercice n'est pas minuté"));
        }
        if (jdbcTemplate.queryForList("SELECT * FROM student WHERE id = ?", studentId).isEmpty()) {
            return ResponseEntity.status(404).body(new ErrorResponse("Étudiant introuvable"));
        }
        List<Map<String, Object>> exerciseStarts = jdbcTemplate.queryForList(
                "SELECT started_at FROM exercise_start WHERE exercise_id = ? AND student_id = ?", id, studentId);
        java.time.LocalDateTime startedAt;
        int responseStatus;
        if (exerciseStarts.isEmpty()) {
            startedAt = java.time.LocalDateTime.now();
            jdbcTemplate.update("INSERT INTO exercise_start (exercise_id, student_id, started_at) VALUES (?, ?, ?)",
                    id, studentId, java.sql.Timestamp.valueOf(startedAt));
            responseStatus = 201;
        } else {
            startedAt = ((java.sql.Timestamp) exerciseStarts.get(0).get("started_at")).toLocalDateTime();
            responseStatus = 200;
        }
        return ResponseEntity.status(responseStatus).body(new ExerciseStartResponse(
                id, studentId, startedAt, durationMinutes, startedAt.plusMinutes(durationMinutes)));
    }

    private Integer durationMinutesOf(java.sql.ResultSet resultSet) throws java.sql.SQLException {
        int durationMinutes = resultSet.getInt("duration_minutes");
        return resultSet.wasNull() ? null : durationMinutes;
    }
}
