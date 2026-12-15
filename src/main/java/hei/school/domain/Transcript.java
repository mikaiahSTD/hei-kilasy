package hei.school.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * The transcript of a student: one line per exercise of the school.
 *
 * @param reference the school reference of the student
 * @param student the name of the student
 * @param email the email of the student
 * @param cohort the promotion of the student
 * @param exercises the lines of the transcript
 * @param average the average of the graded exercises, {@code null} when nothing is graded yet
 */
public record Transcript(
        String reference,
        String student,
        String email,
        String cohort,
        List<TranscriptEntry> exercises,
        BigDecimal average) {
}
