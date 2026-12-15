package hei.school.domain;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * The window of a timed exercise: the student has a fixed amount of time from the moment the
 * exercise starts.
 *
 * <p>This record is not wired into the API nor into the database: it shows that the window of an
 * exercise can be composed of another rule than the fixed deadline, without changing the code
 * that uses the windows.
 *
 * @param startedAt the moment the student started the exercise
 * @param limit the duration of the exercise
 */
public record TimeLimit(LocalDateTime startedAt, Duration limit) implements SubmissionWindow {

    public TimeLimit {
        if (startedAt == null) {
            throw new IllegalArgumentException("Le moment de démarrage est obligatoire");
        }
        if (limit == null || limit.isNegative() || limit.isZero()) {
            throw new IllegalArgumentException("La durée doit être strictement positive");
        }
    }

    @Override
    public boolean isLate(LocalDateTime submittedAt) {
        return submittedAt.isAfter(startedAt.plus(limit));
    }

    /**
     * The moment the student must have finished.
     *
     * @return the end of the window
     */
    public LocalDateTime endsAt() {
        return startedAt.plus(limit);
    }
}
