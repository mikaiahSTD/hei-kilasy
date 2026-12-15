package hei.school.domain;

/**
 * The exercise has no countdown, so it cannot be started.
 */
public class ExerciseNotTimedException extends RuntimeException {

    private final long exerciseId;

    public ExerciseNotTimedException(long exerciseId) {
        super("Cet exercice n'est pas minuté");
        this.exerciseId = exerciseId;
    }

    public long exerciseId() {
        return exerciseId;
    }
}
