package hei.school;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SubmissionController {

    private static final Logger LOGGER = LoggerFactory.getLogger(SubmissionController.class);

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JavaMailSender mailSender;

    @PostMapping("/exercises/{id}/submissions")
    public ResponseEntity<?> submit(@PathVariable long id, @RequestBody Map<String, Object> body) {
        if (body.get("studentId") == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "studentId est obligatoire"));
        }
        long studentId = ((Number) body.get("studentId")).longValue();
        String content = (String) body.get("content");
        String repoUrl = (String) body.get("repoUrl");
        if ((content == null || content.isBlank()) && (repoUrl == null || repoUrl.isBlank())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Il faut du code ou un lien vers un dépôt GitHub"));
        }
        if (repoUrl != null && !repoUrl.isBlank() && !repoUrl.startsWith("https://github.com/")) {
            return ResponseEntity.badRequest().body(Map.of("error", "Le lien doit pointer vers GitHub"));
        }

        List<Map<String, Object>> exercises = jdbcTemplate.queryForList("SELECT * FROM exercise WHERE id = ?", id);
        if (exercises.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Exercice introuvable"));
        }
        List<Map<String, Object>> students = jdbcTemplate.queryForList("SELECT * FROM student WHERE id = ?", studentId);
        if (students.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Étudiant introuvable"));
        }
        Integer existingSubmissions = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM submission WHERE exercise_id = ? AND student_id = ?", Integer.class, id, studentId);
        if (existingSubmissions != null && existingSubmissions > 0) {
            return ResponseEntity.status(409).body(Map.of("error", "Cet étudiant a déjà soumis cet exercice"));
        }

        LocalDate deadline = exercises.get(0).get("deadline") == null ? null
                : ((java.sql.Date) exercises.get(0).get("deadline")).toLocalDate();
        Integer durationMinutes = (Integer) exercises.get(0).get("duration_minutes");
        LocalDateTime submittedAt = LocalDateTime.now();
        if (durationMinutes != null) {
            List<Map<String, Object>> exerciseStarts = jdbcTemplate.queryForList(
                    "SELECT started_at FROM exercise_start WHERE exercise_id = ? AND student_id = ?", id, studentId);
            if (exerciseStarts.isEmpty()) {
                return ResponseEntity.status(422).body(Map.of("error",
                        "Cet exercice est minuté : démarrez-le avec POST /exercises/" + id + "/start avant de soumettre"));
            }
            LocalDateTime startedAt = ((Timestamp) exerciseStarts.get(0).get("started_at")).toLocalDateTime();
            if (submittedAt.isAfter(startedAt.plusMinutes(durationMinutes))) {
                return ResponseEntity.status(422).body(Map.of("error",
                        "Temps écoulé : l'exercice durait " + durationMinutes + " minutes et a été démarré à " + startedAt));
            }
        }
        boolean late = deadline != null && submittedAt.toLocalDate().isAfter(deadline);

        jdbcTemplate.update(
                "INSERT INTO submission (exercise_id, student_id, content, repo_url, submitted_at) VALUES (?, ?, ?, ?, ?)",
                id, studentId, content, repoUrl, Timestamp.valueOf(submittedAt));
        Long submissionId = jdbcTemplate.queryForObject("SELECT max(id) FROM submission", Long.class);

        Map<String, Object> result = new HashMap<>();
        result.put("id", submissionId);
        result.put("submittedAt", submittedAt);
        result.put("late", late);
        result.put("message", late ? "Soumission enregistrée, mais en retard" : "Soumission enregistrée");
        return ResponseEntity.status(201).body(result);
    }

    @GetMapping("/submissions/{id}")
    public ResponseEntity<?> get(@PathVariable long id) {
        List<Map<String, Object>> submissionRows = jdbcTemplate.queryForList(
                "SELECT s.*, e.title, e.deadline, e.max_points FROM submission s JOIN exercise e ON e.id = s.exercise_id WHERE s.id = ?",
                id);
        if (submissionRows.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Soumission introuvable"));
        }
        Map<String, Object> submission = submissionRows.get(0);
        LocalDate deadline = submission.get("deadline") == null ? null
                : ((java.sql.Date) submission.get("deadline")).toLocalDate();
        LocalDateTime submittedAt = ((Timestamp) submission.get("submitted_at")).toLocalDateTime();

        Map<String, Object> result = new HashMap<>();
        result.put("id", submission.get("id"));
        result.put("exercise", submission.get("title"));
        result.put("studentId", submission.get("student_id"));
        result.put("content", submission.get("content"));
        result.put("repoUrl", submission.get("repo_url"));
        result.put("submittedAt", submittedAt);
        result.put("late", deadline != null && submittedAt.toLocalDate().isAfter(deadline));
        if (submission.get("raw_points") != null) {
            BigDecimal rawPoints = (BigDecimal) submission.get("raw_points");
            BigDecimal maxPoints = (BigDecimal) submission.get("max_points");
            result.put("rawPoints", rawPoints.doubleValue());
            BigDecimal grade = Grades.applyPenalty(
                    Grades.gradeOutOf20(rawPoints, maxPoints),
                    Lateness.penaltyRate(deadline, submittedAt));
            result.put("grade", grade.doubleValue());
            result.put("feedback", submission.get("feedback"));
        }
        return ResponseEntity.ok(result);
    }

    @PutMapping("/submissions/{id}/grade")
    public ResponseEntity<?> grade(@PathVariable long id, @RequestBody Map<String, Object> body) {
        if (body.get("points") == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "points est obligatoire"));
        }
        double points = ((Number) body.get("points")).doubleValue();
        String feedback = (String) body.get("feedback");

        Optional<Map<String, Object>> submissionToGrade = findSubmissionToGrade(id);
        if (submissionToGrade.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Soumission introuvable"));
        }
        Map<String, Object> submission = submissionToGrade.get();

        double maxPoints = ((BigDecimal) submission.get("max_points")).doubleValue();
        if (points < 0 || points > maxPoints) {
            return ResponseEntity.badRequest().body(Map.of("error", "Les points doivent être entre 0 et " + maxPoints));
        }

        LocalDate deadline = deadlineOf(submission);
        LocalDateTime submittedAt = submittedAtOf(submission);
        BigDecimal grade = computeGrade(points, maxPoints, deadline, submittedAt);

        saveGrade(id, points, feedback);
        notifyStudent(submission, grade, feedback);

        return ResponseEntity.ok(gradeResponse(id, points, maxPoints, grade, deadline, submittedAt, feedback));
    }

    private Optional<Map<String, Object>> findSubmissionToGrade(long submissionId) {
        List<Map<String, Object>> submissionRows = jdbcTemplate.queryForList(
                "SELECT s.*, e.title, e.deadline, e.max_points, st.full_name, st.email, st.phone "
                        + "FROM submission s JOIN exercise e ON e.id = s.exercise_id JOIN student st ON st.id = s.student_id "
                        + "WHERE s.id = ?",
                submissionId);
        return submissionRows.stream().findFirst();
    }

    private LocalDate deadlineOf(Map<String, Object> submission) {
        return submission.get("deadline") == null ? null
                : ((java.sql.Date) submission.get("deadline")).toLocalDate();
    }

    private LocalDateTime submittedAtOf(Map<String, Object> submission) {
        return ((Timestamp) submission.get("submitted_at")).toLocalDateTime();
    }

    /** The grade out of 20, minus the penalty of the late submission. */
    private BigDecimal computeGrade(double points, double maxPoints, LocalDate deadline, LocalDateTime submittedAt) {
        return Grades.applyPenalty(
                Grades.gradeOutOf20(BigDecimal.valueOf(points), BigDecimal.valueOf(maxPoints)),
                Lateness.penaltyRate(deadline, submittedAt));
    }

    private void saveGrade(long submissionId, double points, String feedback) {
        jdbcTemplate.update("UPDATE submission SET raw_points = ?, feedback = ?, graded_at = now() WHERE id = ?",
                points, feedback, submissionId);
    }

    private void notifyStudent(Map<String, Object> submission, BigDecimal grade, String feedback) {
        sendGradeEmail(submission, grade, feedback);
        printGradeSms(submission, grade);
    }

    private void sendGradeEmail(Map<String, Object> submission, BigDecimal grade, String feedback) {
        String exerciseTitle = (String) submission.get("title");
        String studentFullName = (String) submission.get("full_name");
        String studentFirstName = studentFullName.split(" ")[0];

        SimpleMailMessage emailMessage = new SimpleMailMessage();
        emailMessage.setFrom("notes@kilasy.test");
        emailMessage.setTo((String) submission.get("email"));
        emailMessage.setSubject("Kilasy : nouvelle note pour " + exerciseTitle);
        String emailBody = "Bonjour " + studentFirstName + ",\n\n"
                + "Ta note pour « " + exerciseTitle + " » est disponible : " + grade + "/20.\n";
        if (feedback != null && !feedback.isBlank()) {
            emailBody += "\nCommentaire de l'enseignant : " + feedback + "\n";
        }
        emailBody += "\nL'équipe Kilasy";
        emailMessage.setText(emailBody);

        try {
            mailSender.send(emailMessage);
            LOGGER.info("Email de note envoyé à {}", submission.get("email"));
        } catch (MailException mailFailure) {
            // The grade is saved: a failing notification must not fail the grading.
            LOGGER.warn("Email de note non envoyé à {} : {}", submission.get("email"), mailFailure.getMessage());
        }
    }

    /** The SMS provider is not chosen yet: the message is only logged. */
    private void printGradeSms(Map<String, Object> submission, BigDecimal grade) {
        LOGGER.info("[SMS] {} : Votre note pour « {} » est disponible : {}/20.",
                submission.get("phone"), submission.get("title"), grade.toPlainString().replace('.', ','));
    }

    private Map<String, Object> gradeResponse(long submissionId, double points, double maxPoints, BigDecimal grade,
                                              LocalDate deadline, LocalDateTime submittedAt, String feedback) {
        Map<String, Object> result = new HashMap<>();
        result.put("id", submissionId);
        result.put("rawPoints", points);
        result.put("maxPoints", maxPoints);
        result.put("grade", grade);
        result.put("late", Lateness.isLate(deadline, submittedAt));
        result.put("feedback", feedback);
        return result;
    }
}
