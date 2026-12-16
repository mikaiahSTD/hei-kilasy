package hei.school.domain;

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
