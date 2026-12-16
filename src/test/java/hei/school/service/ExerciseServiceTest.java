package hei.school.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import hei.school.domain.Exercise;
import hei.school.domain.ExerciseNotFoundException;
import hei.school.domain.ExerciseNotTimedException;
import hei.school.domain.ExerciseStart;
import hei.school.domain.InvalidRequestException;
import hei.school.domain.Student;
import hei.school.domain.StudentNotFoundException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests of the exercise rules: no database and no Spring context.
 */
class ExerciseServiceTest {

    private static final Student STUDENT = new Student(
            1, "STD24001", "Alice", "alice@etu.kilasy.test", "+261 34 00 000 01", "L3-A");

    private static final Exercise TIMED_EXERCISE = new Exercise(
            1, 1, "Quiz Java", "Répondre au quiz", new BigDecimal("20"),
            LocalDate.now().plusDays(1), 30);

    private final FakeExercises exercises = new FakeExercises();
    private final FakeStudents students = new FakeStudents();
    private final ExerciseService exerciseService = new ExerciseService(exercises, students);

    @Test
    @DisplayName("the exercises of the school are listed")
    void listsTheExercises() {
        exercises.give(TIMED_EXERCISE);

        assertThat(exerciseService.list()).containsExactly(TIMED_EXERCISE);
    }

    @Test
    @DisplayName("an exercise is read")
    void readsAnExercise() {
        exercises.give(TIMED_EXERCISE);

        assertThat(exerciseService.read(1)).isEqualTo(TIMED_EXERCISE);
    }

    @Test
    @DisplayName("an exercise that does not exist cannot be read")
    void refusesToReadAnUnknownExercise() {
        assertThatThrownBy(() -> exerciseService.read(9999))
                .isInstanceOf(ExerciseNotFoundException.class);
    }

    @Test
    @DisplayName("a published exercise takes the scale of 20 and the default teacher")
    void publishesAnExerciseWithTheDefaultScale() {
        LocalDate tomorrow = LocalDate.now().plusDays(1);

        Exercise published = exerciseService.publish("Tri à bulles", "Implémenter le tri à bulles",
                tomorrow.toString(), null, null, null);

        assertThat(published.title()).isEqualTo("Tri à bulles");
        assertThat(published.maxPoints()).isEqualByComparingTo("20");
        assertThat(published.teacherId()).isEqualTo(1);
        assertThat(published.deadline()).isEqualTo(tomorrow);
        assertThat(published.durationMinutes()).isNull();
        assertThat(exercises.findById(published.id())).isPresent();
    }

    @Test
    @DisplayName("a published exercise keeps the scale and the teacher it is given")
    void publishesAnExerciseWithItsOwnScaleAndTeacher() {
        LocalDate tomorrow = LocalDate.now().plusDays(1);

        Exercise published = exerciseService.publish("Quiz Java", "Répondre au quiz", tomorrow.toString(),
                30, 10.0, 7L);

        assertThat(published.maxPoints()).isEqualByComparingTo("10");
        assertThat(published.teacherId()).isEqualTo(7);
        assertThat(published.durationMinutes()).isEqualTo(30);
    }

    @Test
    @DisplayName("an exercise without title is refused")
    void refusesAnExerciseWithoutTitle() {
        String deadline = LocalDate.now().plusDays(1).toString();

        assertThatThrownBy(() -> exerciseService.publish(" ", "description", deadline, null, null, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("Le titre est obligatoire");
    }

    @Test
    @DisplayName("an exercise without deadline and without duration is refused")
    void refusesAnExerciseWithoutDeadlineNorDuration() {
        assertThatThrownBy(() -> exerciseService.publish("Titre", "description", null, null, null, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("minutes");
    }

    @Test
    @DisplayName("a malformed deadline is refused")
    void refusesAMalformedDeadline() {
        assertThatThrownBy(() -> exerciseService.publish("Titre", "description", "10/11/2026", null, null, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("L'échéance doit être au format AAAA-MM-JJ");
    }

    @Test
    @DisplayName("a deadline in the past is refused")
    void refusesADeadlineInThePast() {
        String deadline = LocalDate.now().minusDays(1).toString();

        assertThatThrownBy(() -> exerciseService.publish("Titre", "description", deadline, null, null, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("L'échéance doit être dans le futur");
    }

    @Test
    @DisplayName("a duration that is not positive is refused")
    void refusesANonPositiveDuration() {
        String deadline = LocalDate.now().plusDays(1).toString();

        assertThatThrownBy(() -> exerciseService.publish("Titre", "description", deadline, 0, null, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("La durée doit être positive");
    }

    @Test
    @DisplayName("a scale that is not positive is refused")
    void refusesANonPositiveScale() {
        String deadline = LocalDate.now().plusDays(1).toString();

        assertThatThrownBy(() -> exerciseService.publish("Titre", "description", deadline, null, 0.0, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("Le barème doit être positif");
    }

    @Test
    @DisplayName("a timed exercise is started and its countdown is kept")
    void startsATimedExercise() {
        exercises.give(TIMED_EXERCISE);
        students.give(STUDENT);

        ExerciseStart start = exerciseService.start(1, 1L);

        assertThat(start.newlyStarted()).isTrue();
        assertThat(start.durationMinutes()).isEqualTo(30);
        assertThat(start.endsAt()).isEqualTo(start.startedAt().plusMinutes(30));
        assertThat(exercises.recordedStart(1, 1)).contains(start.startedAt());
    }

    @Test
    @DisplayName("starting a timed exercise twice keeps the first start")
    void keepsTheFirstStartOfATimedExercise() {
        exercises.give(TIMED_EXERCISE);
        students.give(STUDENT);
        LocalDateTime firstStart = LocalDateTime.now().minusMinutes(5);
        exercises.giveStart(1, 1, firstStart);

        ExerciseStart start = exerciseService.start(1, 1L);

        assertThat(start.newlyStarted()).isFalse();
        assertThat(start.startedAt()).isEqualTo(firstStart);
    }

    @Test
    @DisplayName("an exercise without countdown cannot be started")
    void refusesToStartAnExerciseWithoutCountdown() {
        Exercise exercise = new Exercise(2, 1, "Tri à bulles", "Implémenter le tri à bulles", new BigDecimal("20"),
                LocalDate.now().plusDays(1), null);
        exercises.give(exercise);
        students.give(STUDENT);

        assertThatThrownBy(() -> exerciseService.start(2, 1L))
                .isInstanceOf(ExerciseNotTimedException.class);
    }

    @Test
    @DisplayName("an exercise cannot be started for an unknown student")
    void refusesToStartAnExerciseForAnUnknownStudent() {
        exercises.give(TIMED_EXERCISE);

        assertThatThrownBy(() -> exerciseService.start(1, 9999L))
                .isInstanceOf(StudentNotFoundException.class);
    }

    @Test
    @DisplayName("an exercise cannot be started without student")
    void refusesToStartWithoutStudent() {
        exercises.give(TIMED_EXERCISE);

        assertThatThrownBy(() -> exerciseService.start(1, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("studentId est obligatoire");
    }
}
