package hei.school.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import hei.school.domain.Exercise;
import hei.school.domain.Grade;
import hei.school.domain.Grades;
import hei.school.domain.InvalidGradeException;
import hei.school.domain.InvalidRequestException;
import hei.school.domain.Lateness;
import hei.school.domain.Student;
import hei.school.domain.SubmissionNotFoundException;
import hei.school.domain.SubmissionToGrade;
import hei.school.notification.EmailGradeNotifier;
import hei.school.notification.SmsGradeNotifier;
import hei.school.persistence.JdbcSubmissionRepository;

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

    private final JdbcSubmissionRepository submissionRepository;
    private final EmailGradeNotifier emailNotifier;
    private final SmsGradeNotifier smsNotifier;

    public GradingService(JdbcSubmissionRepository submissionRepository, EmailGradeNotifier emailNotifier,
                           SmsGradeNotifier smsNotifier) {
        this.submissionRepository = submissionRepository;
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
        SubmissionToGrade submissionToGrade = submissionRepository.findToGrade(submissionId)
                .orElseThrow(() -> new SubmissionNotFoundException(submissionId));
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

        submissionRepository.saveGrade(submissionId, rawPoints, feedback);

        Grade grade = new Grade(submissionId, exercise.title(), rawPoints, maxPoints, gradeOutOf20, late, feedback);
        notifyStudent(submissionToGrade.student(), grade);
        return grade;
    }

    private void notifyStudent(Student student, Grade grade) {
        emailNotifier.gradePublished(student, grade);
        smsNotifier.gradePublished(student, grade);
    }
}
