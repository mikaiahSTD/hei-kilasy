package hei.school.web;

import jakarta.validation.Valid;

import hei.school.domain.Grade;
import hei.school.service.GradingService;
import hei.school.web.dto.GradeRequest;
import hei.school.web.dto.GradeResponse;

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
