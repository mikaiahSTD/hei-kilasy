package hei.school.domain;

public class DuplicateSubmissionException extends RuntimeException {

    public DuplicateSubmissionException() {
        super("Cet étudiant a déjà soumis cet exercice");
    }
}
