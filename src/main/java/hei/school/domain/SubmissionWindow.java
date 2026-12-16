package hei.school.domain;

import java.time.LocalDateTime;

/**
 * The window during which a student may submit an exercise.
 *
 * <p>A window is composed, not inherited: an exercise may close on a fixed day, after a fixed
 * duration, both or neither.
 */
public interface SubmissionWindow {

    boolean isLate(LocalDateTime submittedAt);
}
