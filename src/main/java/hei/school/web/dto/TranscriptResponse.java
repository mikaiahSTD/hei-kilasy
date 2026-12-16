package hei.school.web.dto;

import java.math.BigDecimal;
import java.util.List;

import hei.school.domain.Transcript;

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

    public static TranscriptResponse from(Transcript transcript) {
        return new TranscriptResponse(
                transcript.reference(),
                transcript.student(),
                transcript.email(),
                transcript.cohort(),
                transcript.exercises().stream().map(TranscriptLineResponse::from).toList(),
                transcript.average());
    }
}
