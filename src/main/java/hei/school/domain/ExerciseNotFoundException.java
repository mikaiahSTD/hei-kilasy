package hei.school.domain;

public class ExerciseNotFoundException extends RuntimeException {

    private final long exerciseId;

    public ExerciseNotFoundException(long exerciseId) {
        super("Exercice introuvable");
        this.exerciseId = exerciseId;
    }

    public long exerciseId() {
        return exerciseId;
    }
}
