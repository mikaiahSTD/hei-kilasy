package hei.school.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import hei.school.domain.Transcript;
import hei.school.domain.TranscriptEntry;
import hei.school.service.StudentService;
import hei.school.service.TranscriptService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * The HTTP side of the students: the list of the students and the transcript of one of them.
 */
@RestController
public class StudentController {

    private final StudentService studentService;
    private final TranscriptService transcriptService;

    public StudentController(StudentService studentService, TranscriptService transcriptService) {
        this.studentService = studentService;
        this.transcriptService = transcriptService;
    }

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
    }

    /**
     * The transcript of a student, as the API publishes it.
     */
    public record TranscriptResponse(
            String reference,
            String student,
            String email,
            String cohort,
            List<TranscriptLineResponse> exercises,
            BigDecimal average) {
    }

    /**
     * One line of the transcript: an exercise and what the student did with it.
     *
     * <p>The fields that do not apply to the line are absent from the JSON, not null.
     */
    public record TranscriptLineResponse(
            String exercise,
            LocalDate deadline,
            @JsonInclude(JsonInclude.Include.NON_NULL) Integer durationMinutes,
            @JsonInclude(JsonInclude.Include.NON_NULL) LocalDateTime submittedAt,
            @JsonInclude(JsonInclude.Include.NON_NULL) Boolean late,
            @JsonInclude(JsonInclude.Include.NON_NULL) Long timeUsedMinutes,
            String status,
            BigDecimal grade,
            @JsonInclude(JsonInclude.Include.NON_NULL) String feedback) {
    }

    @GetMapping("/students")
    public List<StudentSummary> list() {
        return studentService.list().stream()
                .map(student -> new StudentSummary(
                        student.id(),
                        student.reference(),
                        student.fullName(),
                        student.email(),
                        student.phone(),
                        student.cohort()))
                .toList();
    }

    @GetMapping("/students/{id}/transcript")
    public ResponseEntity<TranscriptResponse> transcript(@PathVariable long id) {
        Transcript transcript = transcriptService.build(id);

        return ResponseEntity.ok(new TranscriptResponse(
                transcript.reference(),
                transcript.student(),
                transcript.email(),
                transcript.cohort(),
                transcript.exercises().stream().map(this::lineOf).toList(),
                transcript.average()));
    }

    private TranscriptLineResponse lineOf(TranscriptEntry entry) {
        return new TranscriptLineResponse(
                entry.exercise(),
                entry.deadline(),
                entry.durationMinutes(),
                entry.submittedAt(),
                entry.late(),
                entry.timeUsedMinutes(),
                entry.status(),
                entry.grade(),
                entry.feedback());
    }
}
