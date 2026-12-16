package hei.school.web.dto;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonInclude;

import hei.school.domain.Exercise;
import hei.school.domain.Submission;
import hei.school.domain.SubmissionReview;

/**
 * The body returned by the reading of a submission.
 *
 * <p>The fields of the grade are absent from the JSON when the submission is not graded yet.
 */
public record SubmissionDetails(
        Long id,
        String exercise,
        Long studentId,
        String content,
        String repoUrl,
        LocalDateTime submittedAt,
        boolean late,
        @JsonInclude(JsonInclude.Include.NON_NULL) Double rawPoints,
        @JsonInclude(JsonInclude.Include.NON_NULL) Double grade,
        @JsonInclude(JsonInclude.Include.NON_NULL) String feedback) {

    public static SubmissionDetails from(SubmissionReview review) {
        Submission submission = review.submission();
        Exercise exercise = review.exercise();
        Double rawPoints = review.isGraded() ? submission.rawPoints().doubleValue() : null;
        Double grade = review.isGraded() ? review.gradeOutOf20().doubleValue() : null;
        String feedback = review.isGraded() ? submission.feedback() : null;

        return new SubmissionDetails(
                submission.id(),
                exercise.title(),
                submission.studentId(),
                submission.content(),
                submission.repoUrl(),
                submission.submittedAt(),
                review.late(),
                rawPoints,
                grade,
                feedback);
    }
}
