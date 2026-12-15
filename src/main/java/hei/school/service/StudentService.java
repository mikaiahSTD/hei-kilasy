package hei.school.service;

import java.util.List;

import hei.school.domain.Student;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * The students of the school, as the API lists them.
 */
@Service
public class StudentService {

    private static final String FIND_STUDENTS = """
            SELECT id, reference, full_name, email, phone, cohort
            FROM student
            ORDER BY full_name
            """;

    private final JdbcTemplate jdbcTemplate;

    public StudentService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Lists the students of the school, by name.
     *
     * @return the students
     */
    public List<Student> list() {
        return jdbcTemplate.query(FIND_STUDENTS, (resultSet, rowNumber) -> new Student(
                resultSet.getLong("id"),
                resultSet.getString("reference"),
                resultSet.getString("full_name"),
                resultSet.getString("email"),
                resultSet.getString("phone"),
                resultSet.getString("cohort")));
    }
}
