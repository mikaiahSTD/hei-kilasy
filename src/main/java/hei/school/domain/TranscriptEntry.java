package hei.school.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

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
