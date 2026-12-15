package hei.school.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import hei.school.domain.Grades;
import hei.school.domain.Lateness;
import hei.school.domain.Student;
import hei.school.domain.StudentNotFoundException;
import hei.school.domain.Transcript;
import hei.school.domain.TranscriptEntry;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * The transcript of a student: what the student did with every exercise of the school.
 */
@Service
public class TranscriptService {

    private static final int AVERAGE_DECIMALS = 2;

    private static final String FIND_STUDENT = """
            SELECT id, reference, full_name, email, phone, cohort
            FROM student
            WHERE id = ?
            """;

    private static final String FIND_EXERCISES_OF_STUDENT = """
            SELECT e.title, e.deadline, e.duration_minutes, e.max_points,
                   s.id AS submission_id, s.submitted_at, s.raw_points, s.feedback,
                   es.started_at
            FROM exercise e
            LEFT JOIN submission s ON s.exercise_id = e.id AND s.student_id = ?
            LEFT JOIN exercise_start es ON es.exercise_id = e.id AND es.student_id = ?
            ORDER BY e.deadline
            """;

    private final JdbcTemplate jdbcTemplate;

    public TranscriptService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Builds the transcript of a student.
     *
     * @param studentId the student whose transcript is built
     * @return the transcript, with one line per exercise of the school
     * @throws StudentNotFoundException when the student does not exist
     */
    public Transcript build(long studentId) {
        Student student = findStudentOrFail(studentId);
        List<ExerciseRow> exerciseRows = jdbcTemplate.query(FIND_EXERCISES_OF_STUDENT,
                (resultSet, rowNumber) -> new ExerciseRow(
                        resultSet.getString("title"),
                        resultSet.getDate("deadline") == null ? null : resultSet.getDate("deadline").toLocalDate(),
                        resultSet.getObject("duration_minutes", Integer.class),
                        resultSet.getBigDecimal("max_points"),
                        resultSet.getObject("submission_id", Long.class),
                        resultSet.getTimestamp("submitted_at") == null
                                ? null : resultSet.getTimestamp("submitted_at").toLocalDateTime(),
                        resultSet.getBigDecimal("raw_points"),
                        resultSet.getString("feedback"),
                        resultSet.getTimestamp("started_at") == null
                                ? null : resultSet.getTimestamp("started_at").toLocalDateTime()),
                studentId, studentId);

        List<TranscriptEntry> entries = new ArrayList<>();
        BigDecimal totalGrade = BigDecimal.ZERO;
        int gradedCount = 0;
        for (ExerciseRow exerciseRow : exerciseRows) {
            TranscriptEntry entry = entryOf(exerciseRow);
            entries.add(entry);
            if (entry.grade() != null) {
                totalGrade = totalGrade.add(entry.grade());
                gradedCount++;
            }
        }

        return new Transcript(
                student.reference(),
                student.fullName(),
                student.email(),
                student.cohort(),
                entries,
                gradedCount == 0 ? null
                        : totalGrade.divide(BigDecimal.valueOf(gradedCount), AVERAGE_DECIMALS, RoundingMode.HALF_UP));
    }

    private TranscriptEntry entryOf(ExerciseRow row) {
        if (row.submissionId() == null) {
            String status = row.deadline() != null && row.deadline().isBefore(LocalDate.now())
                    ? "NON RENDU" : "À RENDRE";
            return new TranscriptEntry(row.title(), row.deadline(), row.durationMinutes(), null, null, null,
                    status, null, null);
        }

        boolean late = Lateness.isLate(row.deadline(), row.submittedAt());
        Long timeUsedMinutes = timeUsedMinutes(row);
        if (row.rawPoints() == null) {
            return new TranscriptEntry(row.title(), row.deadline(), row.durationMinutes(), row.submittedAt(), late,
                    timeUsedMinutes, "EN ATTENTE DE CORRECTION", null, null);
        }

        BigDecimal grade = Grades.applyPenalty(
                Grades.gradeOutOf20(row.rawPoints(), row.maxPoints()),
                Lateness.penaltyRate(row.deadline(), row.submittedAt()));
        return new TranscriptEntry(row.title(), row.deadline(), row.durationMinutes(), row.submittedAt(), late,
                timeUsedMinutes, "CORRIGÉ", grade, row.feedback());
    }

    private Long timeUsedMinutes(ExerciseRow row) {
        if (row.durationMinutes() == null || row.startedAt() == null) {
            return null;
        }
        return Duration.between(row.startedAt(), row.submittedAt()).toMinutes();
    }

    private Student findStudentOrFail(long studentId) {
        List<Student> students = jdbcTemplate.query(FIND_STUDENT, (resultSet, rowNumber) -> new Student(
                resultSet.getLong("id"),
                resultSet.getString("reference"),
                resultSet.getString("full_name"),
                resultSet.getString("email"),
                resultSet.getString("phone"),
                resultSet.getString("cohort")),
                studentId);
        if (students.isEmpty()) {
            throw new StudentNotFoundException(studentId);
        }
        return students.get(0);
    }

    /** One line of the query that reads the exercises of a student. */
    private record ExerciseRow(
            String title,
            LocalDate deadline,
            Integer durationMinutes,
            BigDecimal maxPoints,
            Long submissionId,
            LocalDateTime submittedAt,
            BigDecimal rawPoints,
            String feedback,
            LocalDateTime startedAt) {
    }
}
