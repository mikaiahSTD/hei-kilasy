package hei.school.domain;

/**
 * The submission of a student, with the exercise and the student it belongs to.
 *
 * <p>This is what the teacher needs to grade a submission.
 */
public record SubmissionToGrade(Submission submission, Exercise exercise, Student student) {
}
