package hei.school.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import hei.school.domain.Grade;
import hei.school.service.GradingService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The HTTP side of the grading: a teacher gives the points of a submission.
 */
@RestController
public class GradingController {

    private final GradingService gradingService;

    public GradingController(GradingService gradingService) {
        this.gradingService = gradingService;
    }

    /**
     * The body of the grading of a submission.
     *
     * @param points the points given by the teacher, on the scale of the exercise
     * @param feedback the comment of the teacher
     */
    public record GradeRequest(
            @NotNull(message = "points est obligatoire") Double points,
            String feedback) {
    }

    /**
     * The body returned by the grading of a submission.
     */
    public record GradeResponse(
            long id,
            double rawPoints,
            double maxPoints,
            double grade,
            boolean late,
            String feedback) {
    }

    @PutMapping("/submissions/{id}/grade")
    public ResponseEntity<GradeResponse> grade(@PathVariable long id, @Valid @RequestBody GradeRequest request) {
        Grade grade = gradingService.grade(id, request.points(), request.feedback());

        return ResponseEntity.ok(new GradeResponse(
                grade.submissionId(),
                grade.rawPoints().doubleValue(),
                grade.maxPoints().doubleValue(),
                grade.gradeOutOf20().doubleValue(),
                grade.late(),
                grade.feedback()));
    }
}
