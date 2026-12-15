package hei.school;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonInclude;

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

    /**
     * The body of the submission of an exercise.
     *
     * @param studentId the student who submits, mandatory
     * @param content the code of the student
     * @param repoUrl the link to the repository of the student
     */
    public record SubmissionRequest(Long studentId, String content, String repoUrl) {
    }

    /**
     * The body returned by the submission of an exercise.
     */
    public record SubmissionResponse(Long id, LocalDateTime submittedAt, boolean late, String message) {
    }

    /**
     * The body returned by the reading of a submission.
     *
     * <p>The fields of the grade are absent from the JSON when the submission is not graded yet.
     */
    public record SubmissionDetails(
            Long id,
            String exercise,
            Long studentId,
            String content,
            String repoUrl,
            LocalDateTime submittedAt,
            boolean late,
            @JsonInclude(JsonInclude.Include.NON_NULL) Double rawPoints,
            @JsonInclude(JsonInclude.Include.NON_NULL) Double grade,
            @JsonInclude(JsonInclude.Include.NON_NULL) String feedback) {
    }

    /**
     * The body of the grading of a submission.
     *
     * @param points the points given by the teacher, on the scale of the exercise
     * @param feedback the comment of the teacher
     */
    public record GradeRequest(Double points, String feedback) {
    }

    /**
     * The body returned by the grading of a submission.
     */
    public record GradeResponse(
            long id,
            double rawPoints,
            double maxPoints,
            double grade,
            boolean late,
            String feedback) {
    }

    @PostMapping("/exercises/{id}/submissions")
    public ResponseEntity<?> submit(@PathVariable long id, @RequestBody SubmissionRequest request) {
        if (request.studentId() == null) {
            return ResponseEntity.badRequest().body(new ErrorResponse("studentId est obligatoire"));
        }
        long studentId = request.studentId();
        String content = request.content();
        String repoUrl = request.repoUrl();
        if ((content == null || content.isBlank()) && (repoUrl == null || repoUrl.isBlank())) {
            return ResponseEntity.badRequest().body(
                    new ErrorResponse("Il faut du code ou un lien vers un dépôt GitHub"));
        }
        if (repoUrl != null && !repoUrl.isBlank() && !repoUrl.startsWith("https://github.com/")) {
            return ResponseEntity.badRequest().body(new ErrorResponse("Le lien doit pointer vers GitHub"));
        }

        List<Map<String, Object>> exercises = jdbcTemplate.queryForList("SELECT * FROM exercise WHERE id = ?", id);
        if (exercises.isEmpty()) {
            return ResponseEntity.status(404).body(new ErrorResponse("Exercice introuvable"));
        }
        List<Map<String, Object>> students = jdbcTemplate.queryForList("SELECT * FROM student WHERE id = ?", studentId);
        if (students.isEmpty()) {
            return ResponseEntity.status(404).body(new ErrorResponse("Étudiant introuvable"));
        }
        Integer existingSubmissions = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM submission WHERE exercise_id = ? AND student_id = ?", Integer.class, id, studentId);
        if (existingSubmissions != null && existingSubmissions > 0) {
            return ResponseEntity.status(409).body(
                    new ErrorResponse("Cet étudiant a déjà soumis cet exercice"));
        }

        LocalDate deadline = exercises.get(0).get("deadline") == null ? null
                : ((java.sql.Date) exercises.get(0).get("deadline")).toLocalDate();
        Integer durationMinutes = (Integer) exercises.get(0).get("duration_minutes");
        LocalDateTime submittedAt = LocalDateTime.now();
        if (durationMinutes != null) {
            List<Map<String, Object>> exerciseStarts = jdbcTemplate.queryForList(
                    "SELECT started_at FROM exercise_start WHERE exercise_id = ? AND student_id = ?", id, studentId);
            if (exerciseStarts.isEmpty()) {
                return ResponseEntity.status(422).body(new ErrorResponse(
                        "Cet exercice est minuté : démarrez-le avec POST /exercises/" + id + "/start avant de soumettre"));
            }
            LocalDateTime startedAt = ((Timestamp) exerciseStarts.get(0).get("started_at")).toLocalDateTime();
            if (submittedAt.isAfter(startedAt.plusMinutes(durationMinutes))) {
                return ResponseEntity.status(422).body(new ErrorResponse(
                        "Temps écoulé : l'exercice durait " + durationMinutes + " minutes et a été démarré à " + startedAt));
            }
        }
        boolean late = Lateness.isLate(deadline, submittedAt);

        jdbcTemplate.update(
                "INSERT INTO submission (exercise_id, student_id, content, repo_url, submitted_at) VALUES (?, ?, ?, ?, ?)",
                id, studentId, content, repoUrl, Timestamp.valueOf(submittedAt));
        Long submissionId = jdbcTemplate.queryForObject("SELECT max(id) FROM submission", Long.class);

        return ResponseEntity.status(201).body(new SubmissionResponse(
                submissionId, submittedAt, late,
                late ? "Soumission enregistrée, mais en retard" : "Soumission enregistrée"));
    }

    @GetMapping("/submissions/{id}")
    public ResponseEntity<?> get(@PathVariable long id) {
        List<Map<String, Object>> submissionRows = jdbcTemplate.queryForList(
                "SELECT s.*, e.title, e.deadline, e.max_points FROM submission s JOIN exercise e ON e.id = s.exercise_id WHERE s.id = ?",
                id);
        if (submissionRows.isEmpty()) {
            return ResponseEntity.status(404).body(new ErrorResponse("Soumission introuvable"));
        }
        Map<String, Object> submission = submissionRows.get(0);
        LocalDate deadline = submission.get("deadline") == null ? null
                : ((java.sql.Date) submission.get("deadline")).toLocalDate();
        LocalDateTime submittedAt = ((Timestamp) submission.get("submitted_at")).toLocalDateTime();

        Double rawPoints = null;
        Double grade = null;
        String feedback = null;
        if (submission.get("raw_points") != null) {
            rawPoints = ((BigDecimal) submission.get("raw_points")).doubleValue();
            grade = computeGrade(rawPoints, ((BigDecimal) submission.get("max_points")).doubleValue(),
                    deadline, submittedAt).doubleValue();
            feedback = (String) submission.get("feedback");
        }

        return ResponseEntity.ok(new SubmissionDetails(
                (Long) submission.get("id"),
                (String) submission.get("title"),
                (Long) submission.get("student_id"),
                (String) submission.get("content"),
                (String) submission.get("repo_url"),
                submittedAt,
                Lateness.isLate(deadline, submittedAt),
                rawPoints,
                grade,
                feedback));
    }

    @PutMapping("/submissions/{id}/grade")
    public ResponseEntity<?> grade(@PathVariable long id, @RequestBody GradeRequest request) {
        if (request.points() == null) {
            return ResponseEntity.badRequest().body(new ErrorResponse("points est obligatoire"));
        }
        double points = request.points();
        String feedback = request.feedback();

        Optional<Map<String, Object>> submissionToGrade = findSubmissionToGrade(id);
        if (submissionToGrade.isEmpty()) {
            return ResponseEntity.status(404).body(new ErrorResponse("Soumission introuvable"));
        }
        Map<String, Object> submission = submissionToGrade.get();

        double maxPoints = ((BigDecimal) submission.get("max_points")).doubleValue();
        if (points < 0 || points > maxPoints) {
            return ResponseEntity.badRequest().body(
                    new ErrorResponse("Les points doivent être entre 0 et " + maxPoints));
        }

        LocalDate deadline = deadlineOf(submission);
        LocalDateTime submittedAt = submittedAtOf(submission);
        BigDecimal grade = computeGrade(points, maxPoints, deadline, submittedAt);

        saveGrade(id, points, feedback);
        notifyStudent(submission, grade, feedback);

        return ResponseEntity.ok(new GradeResponse(
                id, points, maxPoints, grade.doubleValue(), Lateness.isLate(deadline, submittedAt), feedback));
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
}
