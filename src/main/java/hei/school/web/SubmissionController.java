package hei.school.web;

import java.time.LocalDateTime;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import com.fasterxml.jackson.annotation.JsonInclude;

import hei.school.domain.Exercise;
import hei.school.domain.Submission;
import hei.school.domain.SubmissionReceipt;
import hei.school.domain.SubmissionReview;
import hei.school.service.SubmissionService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The HTTP side of the submissions: a student submits, a teacher reads the work.
 */
@RestController
public class SubmissionController {

    private final SubmissionService submissionService;

    public SubmissionController(SubmissionService submissionService) {
        this.submissionService = submissionService;
    }

    /**
     * The body of the submission of an exercise.
     *
     * @param studentId the student who submits, mandatory
     * @param content the code of the student
     * @param repoUrl the link to the repository of the student
     */
    public record SubmissionRequest(
            @NotNull(message = "studentId est obligatoire") Long studentId,
            String content,
            String repoUrl) {
    }

    /**
     * The body returned by the submission of an exercise.
     */
    public record SubmissionResponse(Long id, LocalDateTime submittedAt, boolean late, String message) {
    }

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
    }

    @PostMapping("/exercises/{id}/submissions")
    public ResponseEntity<SubmissionResponse> submit(@PathVariable long id,
                                                     @Valid @RequestBody SubmissionRequest request) {
        SubmissionReceipt receipt = submissionService.submit(id, request.studentId(), request.content(),
                request.repoUrl());
        String message = receipt.late()
                ? "Soumission enregistrée, mais en retard"
                : "Soumission enregistrée";
        return ResponseEntity.status(201).body(new SubmissionResponse(
                receipt.id(), receipt.submittedAt(), receipt.late(), message));
    }

    @GetMapping("/submissions/{id}")
    public ResponseEntity<SubmissionDetails> get(@PathVariable long id) {
        SubmissionReview review = submissionService.read(id);
        Submission submission = review.submission();
        Exercise exercise = review.exercise();

        Double rawPoints = review.isGraded() ? submission.rawPoints().doubleValue() : null;
        Double grade = review.isGraded() ? review.gradeOutOf20().doubleValue() : null;
        String feedback = review.isGraded() ? submission.feedback() : null;

        return ResponseEntity.ok(new SubmissionDetails(
                submission.id(),
                exercise.title(),
                submission.studentId(),
                submission.content(),
                submission.repoUrl(),
                submission.submittedAt(),
                review.late(),
                rawPoints,
                grade,
                feedback));
    }
}
