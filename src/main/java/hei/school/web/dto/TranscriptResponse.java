package hei.school.web.dto;

import java.math.BigDecimal;
import java.util.List;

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
