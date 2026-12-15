package hei.school.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import hei.school.domain.DuplicateSubmissionException;
import hei.school.domain.Exercise;
import hei.school.domain.ExerciseNotFoundException;
import hei.school.domain.ExerciseNotStartedException;
import hei.school.domain.ExerciseTimeExpiredException;
import hei.school.domain.InvalidRequestException;
import hei.school.domain.Student;
import hei.school.domain.StudentNotFoundException;
import hei.school.domain.Submission;
import hei.school.domain.SubmissionNotFoundException;
import hei.school.domain.SubmissionReceipt;
import hei.school.domain.SubmissionReview;
import hei.school.domain.SubmissionWithExercise;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests of the submission rules: no database and no Spring context.
 */
class SubmissionServiceTest {

    private static final Student STUDENT = new Student(
            1, "STD24001", "Alice", "alice@etu.kilasy.test", "+261 34 00 000 01", "L3-A");

    private static final Exercise OPEN_EXERCISE = new Exercise(
            1, 1, "Tri à bulles", "Implémenter le tri à bulles", new BigDecimal("20"),
            LocalDate.now().plusDays(1), null);

    private static final Exercise CLOSED_EXERCISE = new Exercise(
            2, 1, "Pile et file", "Implémenter une pile", new BigDecimal("20"),
            LocalDate.now().minusDays(2), null);

    private static final Exercise TIMED_EXERCISE = new Exercise(
            3, 1, "Quiz Java", "Répondre au quiz", new BigDecimal("20"),
            LocalDate.now().plusDays(1), 30);

    private final FakeExercises exercises = new FakeExercises();
    private final FakeStudents students = new FakeStudents();
    private final FakeSubmissions submissions = new FakeSubmissions();
    private final SubmissionService submissionService =
            new SubmissionService(exercises, students, submissions);

    @Test
    @DisplayName("the submission of a student is recorded")
    void recordsTheSubmission() {
        exercises.give(OPEN_EXERCISE);
        students.give(STUDENT);

        SubmissionReceipt receipt = submissionService.submit(1, 1L, "public class BubbleSort {}", null);

        assertThat(receipt.id()).isPositive();
        assertThat(receipt.late()).isFalse();
        assertThat(submissions.findById(receipt.id())).isPresent();
        assertThat(submissions.findById(receipt.id()).orElseThrow().submission().studentId()).isEqualTo(1);
    }

    @Test
    @DisplayName("a submission without student is refused")
    void refusesAMissingStudent() {
        assertThatThrownBy(() -> submissionService.submit(1, null, "code", null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("studentId est obligatoire");
    }

    @Test
    @DisplayName("a submission without code and without link is refused")
    void refusesASubmissionWithoutCodeNorLink() {
        assertThatThrownBy(() -> submissionService.submit(1, 1L, "  ", null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("code");
    }

    @Test
    @DisplayName("a link that does not point to GitHub is refused")
    void refusesALinkOutsideGithub() {
        assertThatThrownBy(() -> submissionService.submit(1, 1L, null, "https://gitlab.com/etu/student"))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("Le lien doit pointer vers GitHub");
    }

    @Test
    @DisplayName("a submission on an unknown exercise is refused")
    void refusesAnUnknownExercise() {
        students.give(STUDENT);

        assertThatThrownBy(() -> submissionService.submit(9999, 1L, "code", null))
                .isInstanceOf(ExerciseNotFoundException.class);
    }

    @Test
    @DisplayName("a submission of an unknown student is refused")
    void refusesAnUnknownStudent() {
        exercises.give(OPEN_EXERCISE);

        assertThatThrownBy(() -> submissionService.submit(1, 9999L, "code", null))
                .isInstanceOf(StudentNotFoundException.class);
    }

    @Test
    @DisplayName("a second submission on the same exercise is refused")
    void refusesASecondSubmissionOnTheSameExercise() {
        exercises.give(OPEN_EXERCISE);
        students.give(STUDENT);
        submissionService.submit(1, 1L, "code", null);

        assertThatThrownBy(() -> submissionService.submit(1, 1L, "other code", null))
                .isInstanceOf(DuplicateSubmissionException.class)
                .hasMessageContaining("soumis cet exercice");
    }

    @Test
    @DisplayName("a submission sent after the deadline is late")
    void marksASubmissionAfterTheDeadlineAsLate() {
        exercises.give(CLOSED_EXERCISE);
        students.give(STUDENT);

        SubmissionReceipt receipt = submissionService.submit(2, 1L, "code", null);

        assertThat(receipt.late()).isTrue();
    }

    @Test
    @DisplayName("a submission on a timed exercise that was not started is refused")
    void refusesToSubmitToATimedExerciseThatWasNotStarted() {
        exercises.give(TIMED_EXERCISE);
        students.give(STUDENT);

        assertThatThrownBy(() -> submissionService.submit(3, 1L, "code", null))
                .isInstanceOf(ExerciseNotStartedException.class);
    }

    @Test
    @DisplayName("a submission sent after the time allowed is refused")
    void refusesToSubmitAfterTheTimeAllowed() {
        exercises.give(TIMED_EXERCISE);
        students.give(STUDENT);
        exercises.giveStart(3, 1, LocalDateTime.now().minusHours(1));

        assertThatThrownBy(() -> submissionService.submit(3, 1L, "code", null))
                .isInstanceOf(ExerciseTimeExpiredException.class);
    }

    @Test
    @DisplayName("a graded submission is read with its grade out of 20")
    void readsAGradedSubmission() {
        exercises.give(OPEN_EXERCISE);
        submissions.give(new SubmissionWithExercise(
                new Submission(1, 1, 1, "code", null, LocalDateTime.now().minusDays(1), new BigDecimal("16"),
                        "Correct"),
                OPEN_EXERCISE));

        SubmissionReview review = submissionService.read(1);

        assertThat(review.isGraded()).isTrue();
        assertThat(review.gradeOutOf20()).isEqualByComparingTo("16.0");
        assertThat(review.late()).isFalse();
    }

    @Test
    @DisplayName("a late submission is read with the penalty of its delay")
    void readsALateSubmissionWithItsPenalty() {
        Exercise exercise = new Exercise(4, 1, "Tri à bulles", "Implémenter le tri à bulles", new BigDecimal("20"),
                LocalDate.of(2026, 11, 10), null);
        exercises.give(exercise);
        submissions.give(new SubmissionWithExercise(
                new Submission(2, 4, 1, "code", null, LocalDateTime.of(2026, 11, 11, 2, 0), new BigDecimal("16"),
                        "Correct"),
                exercise));

        SubmissionReview review = submissionService.read(2);

        assertThat(review.late()).isTrue();
        assertThat(review.gradeOutOf20()).isEqualByComparingTo("14.4");
    }

    @Test
    @DisplayName("a submission that is not graded yet is read without grade")
    void readsASubmissionThatIsNotGradedYet() {
        exercises.give(OPEN_EXERCISE);
        submissions.give(new SubmissionWithExercise(
                new Submission(3, 1, 1, "code", null, LocalDateTime.now().minusDays(1), null, null),
                OPEN_EXERCISE));

        SubmissionReview review = submissionService.read(3);

        assertThat(review.isGraded()).isFalse();
        assertThat(review.gradeOutOf20()).isNull();
    }

    @Test
    @DisplayName("a submission that does not exist cannot be read")
    void refusesToReadAnUnknownSubmission() {
        assertThatThrownBy(() -> submissionService.read(9999))
                .isInstanceOf(SubmissionNotFoundException.class)
                .hasMessage("Soumission introuvable");
    }

    @Test
    @DisplayName("the exercise of a submission is the one it answers")
    void readsTheExerciseOfTheSubmission() {
        exercises.give(OPEN_EXERCISE);
        submissions.give(new SubmissionWithExercise(
                new Submission(4, 1, 1, "code", null, LocalDateTime.now().minusDays(1), null, null),
                OPEN_EXERCISE));

        SubmissionReview review = submissionService.read(4);

        assertThat(review.exercise()).isEqualTo(OPEN_EXERCISE);
        assertThat(review.submission().feedback()).isNull();
    }
}
