package hei.school.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One line of the transcript of a student: an exercise and what the student did with it.
 *
 * <p>The fields that do not apply to the line are absent, not null.
 */
public record TranscriptEntry(
        String exercise,
        LocalDate deadline,
        Integer durationMinutes,
        LocalDateTime submittedAt,
        Boolean late,
        Long timeUsedMinutes,
        String status,
        BigDecimal grade,
        String feedback) {
}
