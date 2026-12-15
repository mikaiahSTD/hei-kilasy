package hei.school.domain;

import java.time.LocalDateTime;

/**
 * The time allowed for the timed exercise is over.
 */
public class ExerciseTimeExpiredException extends RuntimeException {

    public ExerciseTimeExpiredException(int durationMinutes, LocalDateTime startedAt) {
        super("Temps écoulé : l'exercice durait " + durationMinutes + " minutes et a été démarré à " + startedAt);
    }
}
