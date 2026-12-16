package hei.school.web.dto;

import hei.school.domain.Grade;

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

    public static GradeResponse from(Grade grade) {
        return new GradeResponse(
                grade.submissionId(),
                grade.rawPoints().doubleValue(),
                grade.maxPoints().doubleValue(),
                grade.gradeOutOf20().doubleValue(),
                grade.late(),
                grade.feedback());
    }
}
