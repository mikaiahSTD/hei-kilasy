package hei.school.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import hei.school.domain.Exercise;
import hei.school.domain.Grade;
import hei.school.domain.Grades;
import hei.school.domain.InvalidGradeException;
import hei.school.domain.InvalidRequestException;
import hei.school.domain.Lateness;
import hei.school.domain.Student;
import hei.school.domain.Submission;
import hei.school.domain.SubmissionNotFoundException;
import hei.school.domain.SubmissionToGrade;
import hei.school.notification.EmailGradeNotifier;
import hei.school.notification.SmsGradeNotifier;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * The grading rules of the teachers.
 *
 * <p>Grading a submission means: read it, check the points, compute the grade out of 20, save it
 * and notify the student. The notification never fails the grading: the grade is already saved
 * when the student is notified.
 */
@Service
public class GradingService {

    private static final String FIND_SUBMISSION_TO_GRADE = """
            SELECT s.id AS submission_id, s.exercise_id, s.student_id, s.content, s.repo_url,
                   s.submitted_at, s.raw_points, s.feedback,
                   e.teacher_id, e.title, e.description, e.max_points, e.deadline, e.duration_minutes,
                   st.reference, st.full_name, st.email, st.phone, st.cohort
            FROM submission s
            JOIN exercise e ON e.id = s.exercise_id
            JOIN student st ON st.id = s.student_id
            WHERE s.id = ?
            """;

    private final JdbcTemplate jdbcTemplate;
    private final EmailGradeNotifier emailNotifier;
    private final SmsGradeNotifier smsNotifier;

    public GradingService(JdbcTemplate jdbcTemplate, EmailGradeNotifier emailNotifier, SmsGradeNotifier smsNotifier) {
        this.jdbcTemplate = jdbcTemplate;
        this.emailNotifier = emailNotifier;
        this.smsNotifier = smsNotifier;
    }

    /**
     * Grades a submission and notifies the student.
     *
     * @param submissionId the submission to grade
     * @param points the points given by the teacher, on the scale of the exercise
     * @param feedback the comment of the teacher
     * @return the published grade
     * @throws SubmissionNotFoundException when the submission does not exist
     * @throws InvalidGradeException when the points are outside the scale of the exercise
     */
    public Grade grade(long submissionId, Double points, String feedback) {
        if (points == null) {
            throw new InvalidRequestException("points est obligatoire");
        }
        SubmissionToGrade submissionToGrade = findSubmissionToGrade(submissionId);
        Exercise exercise = submissionToGrade.exercise();
        BigDecimal maxPoints = exercise.maxPoints();
        BigDecimal rawPoints = BigDecimal.valueOf(points);
        if (rawPoints.signum() < 0 || rawPoints.compareTo(maxPoints) > 0) {
            throw new InvalidGradeException(maxPoints);
        }

        LocalDate deadline = exercise.deadline();
        LocalDateTime submittedAt = submissionToGrade.submission().submittedAt();
        BigDecimal gradeOutOf20 = Grades.applyPenalty(
                Grades.gradeOutOf20(rawPoints, maxPoints),
                Lateness.penaltyRate(deadline, submittedAt));
        boolean late = Lateness.isLate(deadline, submittedAt);

        saveGrade(submissionId, rawPoints, feedback);

        Grade grade = new Grade(submissionId, exercise.title(), rawPoints, maxPoints, gradeOutOf20, late, feedback);
        notifyStudent(submissionToGrade.student(), grade);
        return grade;
    }

    private SubmissionToGrade findSubmissionToGrade(long submissionId) {
        List<SubmissionToGrade> submissions = jdbcTemplate.query(FIND_SUBMISSION_TO_GRADE,
                (resultSet, rowNumber) -> new SubmissionToGrade(
                        new Submission(
                                resultSet.getLong("submission_id"),
                                resultSet.getLong("exercise_id"),
                                resultSet.getLong("student_id"),
                                resultSet.getString("content"),
                                resultSet.getString("repo_url"),
                                resultSet.getTimestamp("submitted_at").toLocalDateTime(),
                                resultSet.getBigDecimal("raw_points"),
                                resultSet.getString("feedback")),
                        new Exercise(
                                resultSet.getLong("exercise_id"),
                                resultSet.getLong("teacher_id"),
                                resultSet.getString("title"),
                                resultSet.getString("description"),
                                resultSet.getBigDecimal("max_points"),
                                resultSet.getDate("deadline") == null ? null : resultSet.getDate("deadline").toLocalDate(),
                                resultSet.getObject("duration_minutes", Integer.class)),
                        new Student(
                                resultSet.getLong("student_id"),
                                resultSet.getString("reference"),
                                resultSet.getString("full_name"),
                                resultSet.getString("email"),
                                resultSet.getString("phone"),
                                resultSet.getString("cohort"))),
                submissionId);
        if (submissions.isEmpty()) {
            throw new SubmissionNotFoundException(submissionId);
        }
        return submissions.get(0);
    }

    private void saveGrade(long submissionId, BigDecimal points, String feedback) {
        jdbcTemplate.update("UPDATE submission SET raw_points = ?, feedback = ?, graded_at = now() WHERE id = ?",
                points, feedback, submissionId);
    }

    private void notifyStudent(Student student, Grade grade) {
        emailNotifier.gradePublished(student, grade);
        smsNotifier.gradePublished(student, grade);
    }
}
