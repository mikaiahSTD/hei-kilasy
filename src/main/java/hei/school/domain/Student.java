package hei.school.domain;

/**
 * A student of the school.
 *
 * @param id the identifier of the student
 * @param reference the school reference of the student
 * @param fullName the name of the student
 * @param email the email of the student, used to send the grades
 * @param phone the phone number of the student, used to send the SMS
 * @param cohort the promotion of the student
 */
public record Student(
        long id,
        String reference,
        String fullName,
        String email,
        String phone,
        String cohort) {

    /** The first name of the student, used to greet the student in the notifications. */
    public String firstName() {
        return fullName.split(" ")[0];
    }
}
