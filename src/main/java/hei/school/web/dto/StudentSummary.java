package hei.school.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import hei.school.domain.Student;

/**
 * @param fullName the name of the student, published under the historical field name {@code full_name}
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
