package hei.school.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import hei.school.domain.Exercise;

/**
 * The exercises of the school and the countdowns of the students, kept in memory.
 *
 * <p>It replaces the exercise storage in the tests of the business rules.
 */
final class FakeExercises implements Exercises {

    private final Map<Long, Exercise> exercises = new HashMap<>();
    private final Map<StartKey, LocalDateTime> starts = new HashMap<>();
    private long nextExerciseId = 100;

    void give(Exercise exercise) {
        exercises.put(exercise.id(), exercise);
    }

    void giveStart(long exerciseId, long studentId, LocalDateTime startedAt) {
        starts.put(new StartKey(exerciseId, studentId), startedAt);
    }

    /** The moment a student started an exercise, empty when the exercise was never started. */
    Optional<LocalDateTime> recordedStart(long exerciseId, long studentId) {
        return Optional.ofNullable(starts.get(new StartKey(exerciseId, studentId)));
    }

    @Override
    public List<Exercise> findAll() {
        return List.copyOf(exercises.values());
    }

    @Override
    public Optional<Exercise> findById(long exerciseId) {
        return Optional.ofNullable(exercises.get(exerciseId));
    }

    @Override
    public long publish(long teacherId, String title, String description, BigDecimal maxPoints, LocalDate deadline,
                        Integer durationMinutes) {
        long exerciseId = nextExerciseId++;
        exercises.put(exerciseId,
                new Exercise(exerciseId, teacherId, title, description, maxPoints, deadline, durationMinutes));
        return exerciseId;
    }

    @Override
    public Optional<LocalDateTime> findStart(long exerciseId, long studentId) {
        return recordedStart(exerciseId, studentId);
    }

    @Override
    public void recordStart(long exerciseId, long studentId, LocalDateTime startedAt) {
        starts.put(new StartKey(exerciseId, studentId), startedAt);
    }

    /** The pair of an exercise and a student, the countdown is kept for that pair. */
    private record StartKey(long exerciseId, long studentId) {
    }
}
