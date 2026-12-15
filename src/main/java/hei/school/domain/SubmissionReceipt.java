package hei.school.domain;

import java.time.LocalDateTime;

/**
 * The receipt of a submission, given to the student when it is recorded.
 *
 * @param id the identifier of the submission
 * @param submittedAt the moment of the submission
 * @param late whether the submission was sent after the deadline
 */
public record SubmissionReceipt(long id, LocalDateTime submittedAt, boolean late) {
}
