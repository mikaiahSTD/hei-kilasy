package hei.school.domain;

import java.time.LocalDateTime;

public class ExerciseTimeExpiredException extends RuntimeException {

    public ExerciseTimeExpiredException(int durationMinutes, LocalDateTime startedAt) {
        super("Temps écoulé : l'exercice durait " + durationMinutes + " minutes et a été démarré à " + startedAt);
    }
}
