package hei.school.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The expected business failures are domain exceptions whose messages are written for the user,
 * not for a developer or an operator.
 */
class DomainExceptionTest {

    private static final List<String> TECHNICAL_MARKERS = List.of(
            "java.", "hei.school", "SQL", "Jdbc", "Exception", "at ", "\n");

    @Test
    @DisplayName("every expected business failure is an explicit domain exception with a user message")
    void expectedFailuresAreDomainExceptionsWithUserMessages() {
        List<RuntimeException> exceptions = List.of(
                new DuplicateSubmissionException(),
                new ExerciseNotFoundException(9999),
                new ExerciseNotStartedException(42),
                new ExerciseNotTimedException(7),
                new ExerciseTimeExpiredException(30, LocalDateTime.of(2026, 11, 10, 9, 0)),
                new InvalidGradeException(new BigDecimal("20")),
                new InvalidRequestException("Le titre est obligatoire"),
                new StudentNotFoundException(9999),
                new SubmissionNotFoundException(9999));

        for (RuntimeException exception : exceptions) {
            String message = exception.getMessage();
            assertThat(exception.getClass().getPackageName()).isEqualTo("hei.school.domain");
            assertThat(message).isNotBlank();
            assertThat(TECHNICAL_MARKERS).allSatisfy(marker -> assertThat(message).doesNotContain(marker));
        }
    }
}
