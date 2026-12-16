package hei.school.domain;

import java.time.LocalDateTime;

/**
 * @param late whether the submission was sent after the deadline
 */
public record SubmissionReceipt(long id, LocalDateTime submittedAt, boolean late) {
}
