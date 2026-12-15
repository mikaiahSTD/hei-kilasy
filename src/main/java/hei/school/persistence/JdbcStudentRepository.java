package hei.school.persistence;

import java.util.List;
import java.util.Optional;

import hei.school.domain.Student;
import hei.school.service.Students;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The students of the school, as the database holds them.
 *
 * <p>This repository is the only place that knows the columns of the {@code student} table.
 */
@Repository
public class JdbcStudentRepository implements Students {

    private static final String FIND_ALL = """
            SELECT id, reference, full_name, email, phone, cohort
            FROM student
            ORDER BY full_name
            """;

    private static final String FIND_BY_ID = """
            SELECT id, reference, full_name, email, phone, cohort
            FROM student
            WHERE id = ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public JdbcStudentRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Lists the students of the school, by name.
     *
     * @return the students
     */
    @Override
    public List<Student> findAll() {
        return jdbcTemplate.query(FIND_ALL, (resultSet, rowNumber) -> studentOf(resultSet));
    }

    /**
     * Reads a student.
     *
     * @param studentId the student to read
     * @return the student, empty when it does not exist
     */
    @Override
    public Optional<Student> findById(long studentId) {
        List<Student> students = jdbcTemplate.query(FIND_BY_ID, (resultSet, rowNumber) -> studentOf(resultSet),
                studentId);
        return students.stream().findFirst();
    }

    /**
     * Tells whether a student exists.
     *
     * @param studentId the student to look for
     * @return {@code true} when the student exists
     */
    @Override
    public boolean existsById(long studentId) {
        Integer students = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM student WHERE id = ?", Integer.class, studentId);
        return students != null && students > 0;
    }

    private Student studentOf(java.sql.ResultSet resultSet) throws java.sql.SQLException {
        return new Student(
                resultSet.getLong("id"),
                resultSet.getString("reference"),
                resultSet.getString("full_name"),
                resultSet.getString("email"),
                resultSet.getString("phone"),
                resultSet.getString("cohort"));
    }
}
