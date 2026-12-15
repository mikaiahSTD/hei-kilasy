package hei.school.domain;

/**
 * The submission to grade does not exist.
 */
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
