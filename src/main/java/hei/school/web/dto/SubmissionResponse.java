package hei.school.web.dto;

import java.time.LocalDateTime;

import hei.school.domain.SubmissionReceipt;

/**
 * The body returned by the submission of an exercise.
 */
public record SubmissionResponse(Long id, LocalDateTime submittedAt, boolean late, String message) {

    public static SubmissionResponse from(SubmissionReceipt receipt) {
        String message = receipt.late()
                ? "Soumission enregistrée, mais en retard"
                : "Soumission enregistrée";
        return new SubmissionResponse(receipt.id(), receipt.submittedAt(), receipt.late(), message);
    }
}
