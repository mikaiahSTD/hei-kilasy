package hei.school.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonInclude;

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
