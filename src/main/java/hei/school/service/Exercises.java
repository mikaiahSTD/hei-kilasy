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
     */
    List<Exercise> findAll();

    /**
     * @return the exercise, empty when it does not exist
     */
    Optional<Exercise> findById(long exerciseId);

    /**
     * Publishes an exercise and gives its identifier.
     *
     * @param durationMinutes the duration of a timed exercise, in minutes
     * @return the identifier of the published exercise
     */
    long insert(long teacherId, String title, String description, BigDecimal maxPoints, LocalDate deadline,
                Integer durationMinutes);

    /**
     * @return the moment of the start, empty when the student did not start the exercise
     */
    Optional<LocalDateTime> findStart(long exerciseId, long studentId);

    void recordStart(long exerciseId, long studentId, LocalDateTime startedAt);
}
