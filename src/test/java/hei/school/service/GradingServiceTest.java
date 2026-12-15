package hei.school.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import hei.school.domain.Exercise;
import hei.school.domain.Grade;
import hei.school.domain.InvalidGradeException;
import hei.school.domain.InvalidRequestException;
import hei.school.domain.Student;
import hei.school.domain.Submission;
import hei.school.domain.SubmissionNotFoundException;
import hei.school.domain.SubmissionToGrade;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests of the grading rules: no database, no mail server, no Spring context.
 */
class GradingServiceTest {

    private static final Student STUDENT = new Student(
            1, "STD24001", "Alice", "alice@etu.kilasy.test", "+261 34 00 000 01", "L3-A");

    private static final Exercise EXERCISE = new Exercise(
            1, 1, "Tri à bulles", "Implémenter le tri à bulles", new BigDecimal("20"),
            LocalDate.of(2026, 11, 10), null);

    private static final Submission ON_TIME_SUBMISSION = new Submission(
            1, 1, 1, "public class BubbleSort {}", null, LocalDateTime.of(2026, 11, 9, 18, 0), null, null);

    private static final Submission LATE_SUBMISSION = new Submission(
            2, 1, 1, "public class BubbleSort {}", null, LocalDateTime.of(2026, 11, 11, 2, 0), null, null);

    private final InMemoryGradeableSubmissions submissions = new InMemoryGradeableSubmissions();
    private final RecordingNotifier emailNotifier = new RecordingNotifier();
    private final RecordingNotifier smsNotifier = new RecordingNotifier();
    private final GradingService gradingService =
            new GradingService(submissions, List.of(emailNotifier, smsNotifier));

    @Test
    @DisplayName("the points of the teacher give the grade out of 20")
    void gradesTheSubmission() {
        submissions.give(new SubmissionToGrade(ON_TIME_SUBMISSION, EXERCISE, STUDENT));

        Grade grade = gradingService.grade(1, 16.0, "Correct");

        assertThat(grade.gradeOutOf20()).isEqualByComparingTo("16.0");
        assertThat(grade.rawPoints()).isEqualByComparingTo("16");
        assertThat(grade.maxPoints()).isEqualByComparingTo("20");
        assertThat(grade.late()).isFalse();
        assertThat(grade.feedback()).isEqualTo("Correct");
    }

    @Test
    @DisplayName("the points of the teacher and the comment are saved")
    void savesTheGrade() {
        submissions.give(new SubmissionToGrade(ON_TIME_SUBMISSION, EXERCISE, STUDENT));

        gradingService.grade(1, 12.0, "À revoir");

        assertThat(submissions.savedPoints()).isEqualByComparingTo("12");
        assertThat(submissions.savedFeedback()).isEqualTo("À revoir");
    }

    @Test
    @DisplayName("a late submission loses the penalty of its delay")
    void appliesTheLatePenalty() {
        submissions.give(new SubmissionToGrade(LATE_SUBMISSION, EXERCISE, STUDENT));

        Grade grade = gradingService.grade(2, 16.0, null);

        assertThat(grade.gradeOutOf20()).isEqualByComparingTo("14.4");
        assertThat(grade.late()).isTrue();
    }

    @Test
    @DisplayName("the student is notified of the published grade")
    void notifiesTheStudent() {
        submissions.give(new SubmissionToGrade(ON_TIME_SUBMISSION, EXERCISE, STUDENT));

        Grade grade = gradingService.grade(1, 16.0, "Correct");

        assertThat(emailNotifier.notifications()).hasSize(1);
        assertThat(emailNotifier.notifications().get(0).student()).isEqualTo(STUDENT);
        assertThat(emailNotifier.notifications().get(0).grade()).isEqualTo(grade);
    }

    @Test
    @DisplayName("every channel is notified, and a new one needs no change in the grading")
    void notifiesEveryChannel() {
        submissions.give(new SubmissionToGrade(ON_TIME_SUBMISSION, EXERCISE, STUDENT));

        gradingService.grade(1, 16.0, "Correct");

        assertThat(emailNotifier.notifications()).hasSize(1);
        assertThat(smsNotifier.notifications()).hasSize(1);
    }

    @Test
    @DisplayName("the points are required")
    void refusesMissingPoints() {
        submissions.give(new SubmissionToGrade(ON_TIME_SUBMISSION, EXERCISE, STUDENT));

        assertThatThrownBy(() -> gradingService.grade(1, null, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("points est obligatoire");
    }

    @Test
    @DisplayName("the points cannot be negative")
    void refusesNegativePoints() {
        submissions.give(new SubmissionToGrade(ON_TIME_SUBMISSION, EXERCISE, STUDENT));

        assertThatThrownBy(() -> gradingService.grade(1, -1.0, null))
                .isInstanceOf(InvalidGradeException.class)
                .hasMessage("Les points doivent être entre 0 et 20.0");
    }

    @Test
    @DisplayName("the points cannot exceed the scale of the exercise")
    void refusesTooManyPoints() {
        submissions.give(new SubmissionToGrade(ON_TIME_SUBMISSION, EXERCISE, STUDENT));

        assertThatThrownBy(() -> gradingService.grade(1, 21.0, null))
                .isInstanceOf(InvalidGradeException.class)
                .hasMessage("Les points doivent être entre 0 et 20.0");
    }

    @Test
    @DisplayName("a submission that does not exist cannot be graded")
    void refusesUnknownSubmission() {
        assertThatThrownBy(() -> gradingService.grade(9999, 16.0, null))
                .isInstanceOf(SubmissionNotFoundException.class)
                .hasMessage("Soumission introuvable");
    }

    /** The submissions of the teacher, kept in memory instead of in the database. */
    private static final class InMemoryGradeableSubmissions implements GradeableSubmissions {

        private SubmissionToGrade submissionToGrade;
        private BigDecimal savedPoints;
        private String savedFeedback;

        void give(SubmissionToGrade submissionToGrade) {
            this.submissionToGrade = submissionToGrade;
        }

        BigDecimal savedPoints() {
            return savedPoints;
        }

        String savedFeedback() {
            return savedFeedback;
        }

        @Override
        public Optional<SubmissionToGrade> findToGrade(long submissionId) {
            return Optional.ofNullable(submissionToGrade);
        }

        @Override
        public void saveGrade(long submissionId, BigDecimal points, String feedback) {
            savedPoints = points;
            savedFeedback = feedback;
        }
    }
}
