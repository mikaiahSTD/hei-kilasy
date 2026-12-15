package hei.school;

import java.time.LocalDate;
import java.util.HashMap;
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

    @GetMapping("/exercises")
    public List<Exercise> list() {
        return jdbcTemplate.query("SELECT * FROM exercise ORDER BY deadline", (resultSet, rowNumber) -> {
            Exercise exercise = new Exercise();
            exercise.setId(resultSet.getLong("id"));
            exercise.setTeacherId(resultSet.getLong("teacher_id"));
            exercise.setTitle(resultSet.getString("title"));
            exercise.setDescription(resultSet.getString("description"));
            exercise.setMaxPoints(resultSet.getDouble("max_points"));
            exercise.setDeadline(resultSet.getDate("deadline") == null ? null : resultSet.getDate("deadline").toLocalDate());
            int durationMinutes = resultSet.getInt("duration_minutes");
            exercise.setDurationMinutes(resultSet.wasNull() ? null : durationMinutes);
            return exercise;
        });
    }

    @GetMapping("/exercises/{id}")
    public ResponseEntity<?> get(@PathVariable long id) {
        List<Exercise> exercises = jdbcTemplate.query("SELECT * FROM exercise WHERE id = ?", (resultSet, rowNumber) -> {
            Exercise exercise = new Exercise();
            exercise.setId(resultSet.getLong("id"));
            exercise.setTeacherId(resultSet.getLong("teacher_id"));
            exercise.setTitle(resultSet.getString("title"));
            exercise.setDescription(resultSet.getString("description"));
            exercise.setMaxPoints(resultSet.getDouble("max_points"));
            exercise.setDeadline(resultSet.getDate("deadline") == null ? null : resultSet.getDate("deadline").toLocalDate());
            int durationMinutes = resultSet.getInt("duration_minutes");
            exercise.setDurationMinutes(resultSet.wasNull() ? null : durationMinutes);
            return exercise;
        }, id);
        if (exercises.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Exercice introuvable"));
        }
        return ResponseEntity.ok(exercises.get(0));
    }

    @PostMapping("/exercises")
    public ResponseEntity<?> create(@RequestBody Map<String, Object> body) {
        String title = (String) body.get("title");
        if (title == null || title.trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Le titre est obligatoire"));
        }
        if (body.get("deadline") == null && body.get("durationMinutes") == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Il faut une échéance (format AAAA-MM-JJ), une durée en minutes, ou les deux"));
        }
        LocalDate deadline = null;
        if (body.get("deadline") != null) {
            try {
                deadline = LocalDate.parse((String) body.get("deadline"));
            } catch (Exception ex) {
                return ResponseEntity.badRequest().body(Map.of("error", "L'échéance doit être au format AAAA-MM-JJ"));
            }
            if (deadline.isBefore(LocalDate.now())) {
                return ResponseEntity.badRequest().body(Map.of("error", "L'échéance doit être dans le futur"));
            }
        }
        Integer durationMinutes = null;
        if (body.get("durationMinutes") != null) {
            durationMinutes = ((Number) body.get("durationMinutes")).intValue();
            if (durationMinutes <= 0) {
                return ResponseEntity.badRequest().body(Map.of("error", "La durée doit être positive"));
            }
        }
        double maxPoints = DEFAULT_MAX_POINTS;
        if (body.get("maxPoints") != null) {
            maxPoints = ((Number) body.get("maxPoints")).doubleValue();
        }
        if (maxPoints <= 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "Le barème doit être positif"));
        }
        // TODO: get the logged-in teacher once authentication exists
        long teacherId = DEFAULT_TEACHER_ID;
        if (body.get("teacherId") != null) {
            teacherId = ((Number) body.get("teacherId")).longValue();
        }

        jdbcTemplate.update(
                "INSERT INTO exercise (teacher_id, title, description, max_points, deadline, duration_minutes) VALUES (?, ?, ?, ?, ?, ?)",
                teacherId, title, body.get("description"), maxPoints,
                deadline == null ? null : java.sql.Date.valueOf(deadline), durationMinutes);
        Long exerciseId = jdbcTemplate.queryForObject("SELECT max(id) FROM exercise", Long.class);

        Map<String, Object> result = new HashMap<>();
        result.put("id", exerciseId);
        result.put("title", title);
        result.put("maxPoints", maxPoints);
        result.put("deadline", deadline);
        result.put("durationMinutes", durationMinutes);
        LOGGER.info("Nouvel exercice créé : {} (id {})", title, exerciseId);
        return ResponseEntity.status(201).body(result);
    }

    @PostMapping("/exercises/{id}/start")
    public ResponseEntity<?> start(@PathVariable long id, @RequestBody Map<String, Object> body) {
        if (body.get("studentId") == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "studentId est obligatoire"));
        }
        long studentId = ((Number) body.get("studentId")).longValue();
        List<Map<String, Object>> exercises = jdbcTemplate.queryForList("SELECT * FROM exercise WHERE id = ?", id);
        if (exercises.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Exercice introuvable"));
        }
        Integer durationMinutes = (Integer) exercises.get(0).get("duration_minutes");
        if (durationMinutes == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Cet exercice n'est pas minuté"));
        }
        if (jdbcTemplate.queryForList("SELECT * FROM student WHERE id = ?", studentId).isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Étudiant introuvable"));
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
        Map<String, Object> result = new HashMap<>();
        result.put("exerciseId", id);
        result.put("studentId", studentId);
        result.put("startedAt", startedAt);
        result.put("durationMinutes", durationMinutes);
        result.put("endsAt", startedAt.plusMinutes(durationMinutes));
        return ResponseEntity.status(responseStatus).body(result);
    }
}
