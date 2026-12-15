package hei.school;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonInclude;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Grade transcript of a student.
 */
@Component
public class GradeReport {

    private static final int AVERAGE_DECIMALS = 2;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * The transcript of a student.
     *
     * @param reference the school reference of the student
     * @param student the name of the student
     * @param email the email of the student
     * @param cohort the promotion of the student
     * @param exercises one line per exercise of the school
     * @param average the average of the graded exercises, {@code null} when nothing is graded yet
     */
    public record StudentTranscript(
            String reference,
            String student,
            String email,
            String cohort,
            List<TranscriptLine> exercises,
            BigDecimal average) {
    }

    /**
     * One line of the transcript: an exercise and what the student did with it.
     *
     * <p>The fields that do not apply to the line are absent from the JSON, not null.
     */
    public record TranscriptLine(
            String exercise,
            LocalDate deadline,
            @JsonInclude(JsonInclude.Include.NON_NULL) Integer durationMinutes,
            @JsonInclude(JsonInclude.Include.NON_NULL) LocalDateTime submittedAt,
            @JsonInclude(JsonInclude.Include.NON_NULL) Boolean late,
            @JsonInclude(JsonInclude.Include.NON_NULL) Long timeUsedMinutes,
            String status,
            BigDecimal grade,
            @JsonInclude(JsonInclude.Include.NON_NULL) String feedback) {
    }

    public Optional<StudentTranscript> build(long studentId) {
        List<Map<String, Object>> students = jdbcTemplate.queryForList("SELECT * FROM student WHERE id = ?", studentId);
        if (students.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> student = students.get(0);

        List<Map<String, Object>> reportRows = jdbcTemplate.queryForList(
                "SELECT e.title, e.deadline, e.duration_minutes, e.max_points, s.id AS submission_id, s.submitted_at, s.raw_points, s.feedback, es.started_at "
                        + "FROM exercise e LEFT JOIN submission s ON s.exercise_id = e.id AND s.student_id = ? "
                        + "LEFT JOIN exercise_start es ON es.exercise_id = e.id AND es.student_id = ? "
                        + "ORDER BY e.deadline",
                studentId, studentId);

        List<TranscriptLine> lines = new ArrayList<>();
        BigDecimal totalGrade = BigDecimal.ZERO;
        int gradedCount = 0;
        for (Map<String, Object> reportRow : reportRows) {
            TranscriptLine line = lineOf(reportRow);
            lines.add(line);
            if (line.grade() != null) {
                totalGrade = totalGrade.add(line.grade());
                gradedCount++;
            }
        }

        return Optional.of(new StudentTranscript(
                (String) student.get("reference"),
                (String) student.get("full_name"),
                (String) student.get("email"),
                (String) student.get("cohort"),
                lines,
                gradedCount == 0 ? null
                        : totalGrade.divide(BigDecimal.valueOf(gradedCount), AVERAGE_DECIMALS, RoundingMode.HALF_UP)));
    }

    private TranscriptLine lineOf(Map<String, Object> reportRow) {
        LocalDate deadline = reportRow.get("deadline") == null ? null : ((Date) reportRow.get("deadline")).toLocalDate();
        Integer durationMinutes = (Integer) reportRow.get("duration_minutes");
        String exerciseTitle = (String) reportRow.get("title");

        if (reportRow.get("submission_id") == null) {
            String status = deadline != null && deadline.isBefore(LocalDate.now()) ? "NON RENDU" : "À RENDRE";
            return new TranscriptLine(exerciseTitle, deadline, durationMinutes, null, null, null, status, null, null);
        }

        LocalDateTime submittedAt = ((Timestamp) reportRow.get("submitted_at")).toLocalDateTime();
        boolean late = Lateness.isLate(deadline, submittedAt);
        Long timeUsedMinutes = timeUsedMinutes(durationMinutes, reportRow, submittedAt);

        if (reportRow.get("raw_points") == null) {
            return new TranscriptLine(exerciseTitle, deadline, durationMinutes, submittedAt, late, timeUsedMinutes,
                    "EN ATTENTE DE CORRECTION", null, null);
        }

        BigDecimal rawPoints = (BigDecimal) reportRow.get("raw_points");
        BigDecimal maxPoints = (BigDecimal) reportRow.get("max_points");
        BigDecimal grade = Grades.applyPenalty(
                Grades.gradeOutOf20(rawPoints, maxPoints),
                Lateness.penaltyRate(deadline, submittedAt));
        return new TranscriptLine(exerciseTitle, deadline, durationMinutes, submittedAt, late, timeUsedMinutes,
                "CORRIGÉ", grade, (String) reportRow.get("feedback"));
    }

    private Long timeUsedMinutes(Integer durationMinutes, Map<String, Object> reportRow, LocalDateTime submittedAt) {
        if (durationMinutes == null || reportRow.get("started_at") == null) {
            return null;
        }
        LocalDateTime startedAt = ((Timestamp) reportRow.get("started_at")).toLocalDateTime();
        return Duration.between(startedAt, submittedAt).toMinutes();
    }
}
