package hei.school.web.dto;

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
