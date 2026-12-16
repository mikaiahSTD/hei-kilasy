package hei.school.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import hei.school.domain.Student;

/**
 * A student of the school, as listed by the API.
 *
 * @param id the identifier of the student
 * @param reference the school reference of the student
 * @param fullName the name of the student, published under the historical field name {@code full_name}
 * @param email the email of the student
 * @param phone the phone number of the student
 * @param cohort the promotion of the student
 */
public record StudentSummary(
        Long id,
        String reference,
        @JsonProperty("full_name") String fullName,
        String email,
        String phone,
        String cohort) {

    public static StudentSummary from(Student student) {
        return new StudentSummary(
                student.id(),
                student.reference(),
                student.fullName(),
                student.email(),
                student.phone(),
                student.cohort());
    }
}
