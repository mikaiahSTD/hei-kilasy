package hei.school.domain;

/**
 * The student already submitted this exercise.
 */
public class DuplicateSubmissionException extends RuntimeException {

    public DuplicateSubmissionException() {
        super("Cet étudiant a déjà soumis cet exercice");
    }
}
