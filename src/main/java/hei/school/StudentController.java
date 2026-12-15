package hei.school;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StudentController {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private GradeReport gradeReport;

    /**
     * A student of the school, as listed by the API.
     *
     * @param id the identifier of the student
     * @param reference the school reference of the student
     * @param fullName the name of the student, published under the historical field name {@code full_name}
     * @param email the email of the student
     * @param phone the phone number of the student
     * @param cohort the promotion of the student
     */
    public record StudentSummary(
            Long id,
            String reference,
            @com.fasterxml.jackson.annotation.JsonProperty("full_name") String fullName,
            String email,
            String phone,
            String cohort) {
    }

    @GetMapping("/students")
    public List<StudentSummary> list() {
        return jdbcTemplate.query("SELECT id, reference, full_name, email, phone, cohort FROM student ORDER BY full_name",
                (resultSet, rowNumber) -> new StudentSummary(
                        resultSet.getLong("id"),
                        resultSet.getString("reference"),
                        resultSet.getString("full_name"),
                        resultSet.getString("email"),
                        resultSet.getString("phone"),
                        resultSet.getString("cohort")));
    }

    @GetMapping("/students/{id}/transcript")
    public ResponseEntity<?> transcript(@PathVariable long id) {
        GradeReport.StudentTranscript transcript = gradeReport.build(id);
        if (transcript == null) {
            return ResponseEntity.status(404).body(new ErrorResponse("Étudiant introuvable"));
        }
        return ResponseEntity.ok(transcript);
    }
}
