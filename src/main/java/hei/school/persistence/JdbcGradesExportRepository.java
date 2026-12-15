package hei.school.persistence;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import hei.school.domain.ExportedGrade;
import hei.school.service.ExportedGrades;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The grades of the registrar's export, as the database holds them.
 *
 * <p>This repository is the only place that knows the columns of the {@code submission} table it
 * joins with the {@code student} and {@code exercise} tables.
 */
@Repository
public class JdbcGradesExportRepository implements ExportedGrades {

    private static final String FIND_EXPORTED_GRADES = """
            SELECT st.reference, st.full_name, st.email, st.cohort,
                   e.title, e.deadline, e.max_points,
                   s.submitted_at, s.raw_points
            FROM submission s
            JOIN student st ON st.id = s.student_id
            JOIN exercise e ON e.id = s.exercise_id
            ORDER BY st.full_name, e.deadline
            """;

    private final JdbcTemplate jdbcTemplate;

    public JdbcGradesExportRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Lists the submissions of the students with their exercise, for the registrar's export.
     *
     * @return the submissions to export
     */
    @Override
    public List<ExportedGrade> findAll() {
        return jdbcTemplate.query(FIND_EXPORTED_GRADES, (resultSet, rowNumber) -> {
            LocalDate deadline = resultSet.getDate("deadline") == null
                    ? null : resultSet.getDate("deadline").toLocalDate();
            LocalDateTime submittedAt = resultSet.getTimestamp("submitted_at").toLocalDateTime();
            return new ExportedGrade(
                    resultSet.getString("reference"),
                    resultSet.getString("full_name"),
                    resultSet.getString("email"),
                    resultSet.getString("cohort"),
                    resultSet.getString("title"),
                    deadline,
                    submittedAt,
                    resultSet.getBigDecimal("raw_points"),
                    resultSet.getBigDecimal("max_points"));
        });
    }
}
