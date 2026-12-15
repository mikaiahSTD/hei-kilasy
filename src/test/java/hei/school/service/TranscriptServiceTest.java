package hei.school.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import hei.school.domain.Exercise;
import hei.school.domain.Student;
import hei.school.domain.StudentExercise;
import hei.school.domain.StudentNotFoundException;
import hei.school.domain.Submission;
import hei.school.domain.Transcript;
import hei.school.domain.TranscriptEntry;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests of the transcript rules: no database and no Spring context.
 */
class TranscriptServiceTest {

    private static final Student STUDENT = new Student(
            1, "STD24001", "Alice", "alice@etu.kilasy.test", "+261 34 00 000 01", "L3-A");

    private static final Exercise GRADED_EXERCISE = new Exercise(
            1, 1, "Tri à bulles", "Implémenter le tri à bulles", new BigDecimal("20"),
            LocalDate.of(2026, 11, 10), null);

    private static final Exercise WAITING_EXERCISE = new Exercise(
            2, 1, "Pile et file", "Implémenter une pile", new BigDecimal("10"),
            LocalDate.of(2026, 11, 14), null);

    private static final Exercise MISSING_EXERCISE = new Exercise(
            3, 2, "API REST de réservation", "Exposer une API REST", new BigDecimal("20"),
            LocalDate.now().minusDays(1), null);

    private final FakeStudents students = new FakeStudents();
    private final FakeStudentSubmissions studentSubmissions = new FakeStudentSubmissions();
    private final TranscriptService transcriptService = new TranscriptService(studentSubmissions, students);

    @Test
    @DisplayName("the transcript of a student lists every exercise of the school")
    void listsEveryExercise() {
        students.give(STUDENT);
        studentSubmissions.give(
                new StudentExercise(GRADED_EXERCISE, Optional.of(gradedSubmission()), Optional.empty()),
                new StudentExercise(WAITING_EXERCISE, Optional.of(waitingSubmission()), Optional.empty()),
                new StudentExercise(MISSING_EXERCISE, Optional.empty(), Optional.empty()));

        Transcript transcript = transcriptService.build(1);

        assertThat(transcript.reference()).isEqualTo("STD24001");
        assertThat(transcript.student()).isEqualTo("Alice");
        assertThat(transcript.exercises()).hasSize(3);
    }

    @Test
    @DisplayName("a graded exercise gives its grade and its comment")
    void readsAGradedExercise() {
        students.give(STUDENT);
        studentSubmissions.give(
                new StudentExercise(GRADED_EXERCISE, Optional.of(gradedSubmission()), Optional.empty()));

        TranscriptEntry entry = transcriptService.build(1).exercises().get(0);

        assertThat(entry.status()).isEqualTo("CORRIGÉ");
        assertThat(entry.grade()).isEqualByComparingTo("16.0");
        assertThat(entry.feedback()).isEqualTo("Correct");
        assertThat(entry.late()).isFalse();
    }

    @Test
    @DisplayName("a submission that is not graded yet waits for the teacher")
    void readsAWaitingExercise() {
        students.give(STUDENT);
        studentSubmissions.give(
                new StudentExercise(WAITING_EXERCISE, Optional.of(waitingSubmission()), Optional.empty()));

        TranscriptEntry entry = transcriptService.build(1).exercises().get(0);

        assertThat(entry.status()).isEqualTo("EN ATTENTE DE CORRECTION");
        assertThat(entry.grade()).isNull();
        assertThat(entry.submittedAt()).isNotNull();
    }

    @Test
    @DisplayName("an exercise that was not submitted before its deadline is not rendered")
    void readsAMissingExercise() {
        students.give(STUDENT);
        studentSubmissions.give(
                new StudentExercise(MISSING_EXERCISE, Optional.empty(), Optional.empty()));

        TranscriptEntry entry = transcriptService.build(1).exercises().get(0);

        assertThat(entry.status()).isEqualTo("NON RENDU");
        assertThat(entry.grade()).isNull();
        assertThat(entry.submittedAt()).isNull();
    }

    @Test
    @DisplayName("the average is the mean of the graded exercises, rounded to two decimals")
    void computesTheAverage() {
        students.give(STUDENT);
        studentSubmissions.give(
                new StudentExercise(GRADED_EXERCISE, Optional.of(gradedSubmission()), Optional.empty()),
                new StudentExercise(WAITING_EXERCISE, Optional.of(waitingSubmission()), Optional.empty()));

        Transcript transcript = transcriptService.build(1);

        assertThat(transcript.average()).isEqualByComparingTo("16.00");
    }

    @Test
    @DisplayName("the transcript of an unknown student is refused")
    void refusesUnknownStudent() {
        assertThatThrownBy(() -> transcriptService.build(9999))
                .isInstanceOf(StudentNotFoundException.class)
                .hasMessage("Étudiant introuvable");
    }

    private Submission gradedSubmission() {
        return new Submission(1, 1, 1, "public class BubbleSort {}", null,
                LocalDateTime.of(2026, 11, 9, 18, 0), new BigDecimal("16"), "Correct");
    }

    private Submission waitingSubmission() {
        return new Submission(2, 2, 1, "public class Stack<T> {}", null,
                LocalDateTime.of(2026, 11, 13, 20, 15), null, null);
    }

    /** The students, kept in memory instead of in the database. */
    private static final class FakeStudents implements Students {

        private Student student;

        void give(Student student) {
            this.student = student;
        }

        @Override
        public List<Student> findAll() {
            return student == null ? List.of() : List.of(student);
        }

        @Override
        public Optional<Student> findById(long studentId) {
            return Optional.ofNullable(student);
        }

        @Override
        public boolean existsById(long studentId) {
            return student != null;
        }
    }

    /** The exercises of a student, kept in memory instead of in the database. */
    private static final class FakeStudentSubmissions implements StudentSubmissions {

        private final List<StudentExercise> studentExercises = new ArrayList<>();

        void give(StudentExercise... exercises) {
            studentExercises.addAll(List.of(exercises));
        }

        @Override
        public List<StudentExercise> findByStudent(long studentId) {
            return List.copyOf(studentExercises);
        }
    }
}
