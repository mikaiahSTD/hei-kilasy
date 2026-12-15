package hei.school;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Grade transcript of a student.
 */
@Component
public class GradeReport {

    private static final BigDecimal GRADE_SCALE = new BigDecimal("20");
    private static final BigDecimal PENALTY_PER_DAY = new BigDecimal("0.1");
    private static final int MAX_PENALTY_DAYS = 5;
    private static final long MINUTES_PER_DAY = 1440;
    private static final int GRADE_DECIMALS = 1;
    private static final int AVERAGE_DECIMALS = 2;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    public Map<String, Object> build(long studentId) {
        List<Map<String, Object>> students = jdbcTemplate.queryForList("SELECT * FROM student WHERE id = ?", studentId);
        if (students.isEmpty()) {
            return null;
        }
        Map<String, Object> student = students.get(0);

        List<Map<String, Object>> reportRows = jdbcTemplate.queryForList(
                "SELECT e.title, e.deadline, e.duration_minutes, e.max_points, s.id AS submission_id, s.submitted_at, s.raw_points, s.feedback, es.started_at "
                        + "FROM exercise e LEFT JOIN submission s ON s.exercise_id = e.id AND s.student_id = ? "
                        + "LEFT JOIN exercise_start es ON es.exercise_id = e.id AND es.student_id = ? "
                        + "ORDER BY e.deadline",
                studentId, studentId);

        List<Map<String, Object>> lines = new ArrayList<>();
        BigDecimal totalGrade = BigDecimal.ZERO;
        int gradedCount = 0;
        for (Map<String, Object> reportRow : reportRows) {
            Map<String, Object> line = new LinkedHashMap<>();
            LocalDate deadline = reportRow.get("deadline") == null ? null : ((Date) reportRow.get("deadline")).toLocalDate();
            line.put("exercise", reportRow.get("title"));
            line.put("deadline", deadline);
            if (reportRow.get("duration_minutes") != null) {
                line.put("durationMinutes", reportRow.get("duration_minutes"));
            }

            if (reportRow.get("submission_id") == null) {
                if (deadline != null && deadline.isBefore(LocalDate.now())) {
                    line.put("status", "NON RENDU");
                } else {
                    line.put("status", "À RENDRE");
                }
                line.put("grade", null);
            } else {
                LocalDateTime submittedAt = ((Timestamp) reportRow.get("submitted_at")).toLocalDateTime();
                line.put("submittedAt", submittedAt);
                line.put("late", deadline != null && submittedAt.toLocalDate().isAfter(deadline));
                if (reportRow.get("duration_minutes") != null && reportRow.get("started_at") != null) {
                    LocalDateTime startedAt = ((Timestamp) reportRow.get("started_at")).toLocalDateTime();
                    line.put("timeUsedMinutes", Duration.between(startedAt, submittedAt).toMinutes());
                }
                if (reportRow.get("raw_points") == null) {
                    line.put("status", "EN ATTENTE DE CORRECTION");
                    line.put("grade", null);
                } else {
                    BigDecimal rawPoints = (BigDecimal) reportRow.get("raw_points");
                    BigDecimal maxPoints = (BigDecimal) reportRow.get("max_points");
                    long minutesLate = deadline == null ? 0
                            : Duration.between(deadline.plusDays(1).atStartOfDay(), submittedAt).toMinutes();
                    long daysLate = minutesLate <= 0 ? 0 : (minutesLate + MINUTES_PER_DAY - 1) / MINUTES_PER_DAY;
                    BigDecimal penaltyRate = BigDecimal.valueOf(Math.min(daysLate, MAX_PENALTY_DAYS))
                            .multiply(PENALTY_PER_DAY);
                    BigDecimal grade = rawPoints.multiply(GRADE_SCALE)
                            .divide(maxPoints, GRADE_DECIMALS, RoundingMode.HALF_UP)
                            .multiply(BigDecimal.ONE.subtract(penaltyRate))
                            .setScale(GRADE_DECIMALS, RoundingMode.HALF_UP);
                    line.put("status", "CORRIGÉ");
                    line.put("grade", grade);
                    line.put("feedback", reportRow.get("feedback"));
                    totalGrade = totalGrade.add(grade);
                    gradedCount++;
                }
            }
            lines.add(line);
        }

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("reference", student.get("reference"));
        report.put("student", student.get("full_name"));
        report.put("email", student.get("email"));
        report.put("cohort", student.get("cohort"));
        report.put("exercises", lines);
        report.put("average", gradedCount == 0 ? null
                : totalGrade.divide(BigDecimal.valueOf(gradedCount), AVERAGE_DECIMALS, RoundingMode.HALF_UP));
        return report;
    }
}
