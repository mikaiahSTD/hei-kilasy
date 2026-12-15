package hei.school.domain;

import java.time.LocalDateTime;

/**
 * The window during which a student may submit an exercise.
 *
 * <p>A window is composed, not inherited: an exercise may close on a fixed day, after a fixed
 * duration, both or neither.
 */
public interface SubmissionWindow {

    /**
     * Tells whether a submission sent at this moment is out of the window.
     *
     * @param submittedAt the moment of the submission
     * @return {@code true} when the submission is late
     */
    boolean isLate(LocalDateTime submittedAt);
}
