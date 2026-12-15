package hei.school.domain;

/**
 * A submission and the exercise it answers.
 *
 * @param submission the work of the student
 * @param exercise the exercise the work answers
 */
public record SubmissionWithExercise(Submission submission, Exercise exercise) {
}
