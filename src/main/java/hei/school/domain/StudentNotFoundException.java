package hei.school.domain;

/**
 * The student does not exist.
 */
public class StudentNotFoundException extends RuntimeException {

    private final long studentId;

    public StudentNotFoundException(long studentId) {
        super("Étudiant introuvable");
        this.studentId = studentId;
    }

    public long studentId() {
        return studentId;
    }
}
