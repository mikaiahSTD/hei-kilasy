package hei.school.domain;

public class ExerciseNotStartedException extends RuntimeException {

    public ExerciseNotStartedException(long exerciseId) {
        super("Cet exercice est minuté : démarrez-le avec POST /exercises/" + exerciseId
                + "/start avant de soumettre");
    }
}
