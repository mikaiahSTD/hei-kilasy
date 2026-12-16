package hei.school.domain;

public class SubmissionNotFoundException extends RuntimeException {

    private final long submissionId;

    public SubmissionNotFoundException(long submissionId) {
        super("Soumission introuvable");
        this.submissionId = submissionId;
    }

    public long submissionId() {
        return submissionId;
    }
}
