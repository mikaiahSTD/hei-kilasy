package hei.school.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import hei.school.domain.Exercise;

/**
 * The exercises of the school and the countdowns of the students.
 */
public interface Exercises {

    /**
     * Lists the exercises of the school, the closest deadline first.
     *
     * @return the exercises
     */
    List<Exercise> findAll();

    /**
     * Reads an exercise.
     *
     * @param exerciseId the exercise to read
     * @return the exercise, empty when it does not exist
     */
    Optional<Exercise> findById(long exerciseId);

    /**
     * Publishes an exercise and gives its identifier.
     *
     * @param teacherId the teacher who owns the exercise
     * @param title the title of the exercise
     * @param description the description of the exercise
     * @param maxPoints the scale of the exercise
     * @param deadline the deadline of the exercise
     * @param durationMinutes the duration of a timed exercise, in minutes
     * @return the identifier of the published exercise
     */
    long insert(long teacherId, String title, String description, BigDecimal maxPoints, LocalDate deadline,
                Integer durationMinutes);

    /**
     * Reads the moment a student started a timed exercise.
     *
     * @param exerciseId the exercise
     * @param studentId the student
     * @return the moment of the start, empty when the student did not start the exercise
     */
    Optional<LocalDateTime> findStart(long exerciseId, long studentId);

    /**
     * Records the moment a student starts a timed exercise.
     *
     * @param exerciseId the exercise
     * @param studentId the student
     * @param startedAt the moment of the start
     */
    void recordStart(long exerciseId, long studentId, LocalDateTime startedAt);
}
