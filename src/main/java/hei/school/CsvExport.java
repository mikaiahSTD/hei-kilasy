package hei.school;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Grades export for the registrar's office (opened in Excel, semicolon separator).
 */
@RestController
public class CsvExport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @GetMapping("/exports/grades.csv")
    public ResponseEntity<String> export() {
        List<Map<String, Object>> gradeRows = jdbcTemplate.queryForList(
                "SELECT st.reference, st.full_name, st.email, st.cohort, e.title, e.deadline, s.submitted_at, s.raw_points, e.max_points, "
                        + "(s.submitted_at::date > e.deadline) AS late "
                        + "FROM submission s JOIN student st ON st.id = s.student_id JOIN exercise e ON e.id = s.exercise_id "
                        + "ORDER BY st.full_name, e.deadline");

        StringBuilder csv = new StringBuilder();
        csv.append("reference;etudiant;email;promotion;exercice;echeance;soumis_le;en_retard;note_sur_20\n");
        for (Map<String, Object> gradeRow : gradeRows) {
            String note = "";
            if (gradeRow.get("raw_points") != null) {
                BigDecimal rawPoints = (BigDecimal) gradeRow.get("raw_points");
                BigDecimal maxPoints = (BigDecimal) gradeRow.get("max_points");
                LocalDate deadline = gradeRow.get("deadline") == null ? null
                        : ((java.sql.Date) gradeRow.get("deadline")).toLocalDate();
                LocalDateTime submittedAt = ((java.sql.Timestamp) gradeRow.get("submitted_at")).toLocalDateTime();
                BigDecimal grade = Grades.applyPenalty(
                        Grades.gradeOutOf20(rawPoints, maxPoints),
                        Lateness.penaltyRate(deadline, submittedAt));
                note = grade.toPlainString().replace('.', ',');
            }
            csv.append(gradeRow.get("reference")).append(';')
                    .append(gradeRow.get("full_name")).append(';')
                    .append(gradeRow.get("email")).append(';')
                    .append(gradeRow.get("cohort")).append(';')
                    .append(gradeRow.get("title")).append(';')
                    .append(gradeRow.get("deadline") == null ? "" : gradeRow.get("deadline")).append(';')
                    .append(gradeRow.get("submitted_at")).append(';')
                    .append(Boolean.TRUE.equals(gradeRow.get("late")) ? "oui" : "non").append(';')
                    .append(note).append('\n');
        }

        return ResponseEntity.ok()
                .header("Content-Type", "text/csv; charset=UTF-8")
                .header("Content-Disposition", "attachment; filename=\"notes-kilasy.csv\"")
                .body(csv.toString());
    }
}
