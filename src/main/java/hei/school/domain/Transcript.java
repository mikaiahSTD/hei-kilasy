package hei.school.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * The transcript of a student: one line per exercise of the school.
 *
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
