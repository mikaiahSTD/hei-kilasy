package hei.school.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import hei.school.domain.DuplicateSubmissionException;
import hei.school.domain.ExerciseNotFoundException;
import hei.school.domain.ExerciseNotStartedException;
import hei.school.domain.ExerciseNotTimedException;
import hei.school.domain.ExerciseTimeExpiredException;
import hei.school.domain.InvalidGradeException;
import hei.school.domain.InvalidRequestException;
import hei.school.domain.StudentNotFoundException;
import hei.school.domain.SubmissionNotFoundException;
import hei.school.web.dto.ErrorResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.core.MethodParameter;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Unit tests of every error-to-HTTP mapping, without a database nor a Spring context.
 */
class ApiExceptionHandlerTest {

    private final ApiExceptionHandler handler = new ApiExceptionHandler();
    private final Logger logger = (Logger) LoggerFactory.getLogger(ApiExceptionHandler.class);
    private final ListAppender<ILoggingEvent> loggedEvents = new ListAppender<>();
    private boolean initiallyAdditive;

    @BeforeEach
    void captureLogs() {
        initiallyAdditive = logger.isAdditive();
        logger.setAdditive(false);
        loggedEvents.start();
        logger.addAppender(loggedEvents);
    }

    @AfterEach
    void releaseLogs() {
        logger.detachAppender(loggedEvents);
        loggedEvents.stop();
        logger.setAdditive(initiallyAdditive);
    }

    @Test
    @DisplayName("an unreadable request body is answered with 400")
    void mapsUnreadableBody() {
        ResponseEntity<ErrorResponse> response =
                handler.onUnreadableBody(new HttpMessageNotReadableException("bad JSON", null));

        assertMapping(response, 400, "Le corps de la requête est invalide");
    }

    @Test
    @DisplayName("an invalid request body is answered with 400 and the first validation message")
    void mapsInvalidBody() throws Exception {
        MethodParameter parameter = new MethodParameter(
                ApiExceptionHandlerTest.class.getDeclaredMethod("handlerMethod", String.class), 0);
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "request");
        bindingResult.addError(new FieldError("request", "title", "Le titre est obligatoire"));
        MethodArgumentNotValidException invalidBody =
                new MethodArgumentNotValidException(parameter, bindingResult);

        ResponseEntity<ErrorResponse> response = handler.onInvalidBody(invalidBody);

        assertMapping(response, 400, "Le titre est obligatoire");
    }

    @Test
    @DisplayName("an invalid body without a field message falls back to a generic 400")
    void mapsInvalidBodyWithoutFieldMessage() throws Exception {
        MethodParameter parameter = new MethodParameter(
                ApiExceptionHandlerTest.class.getDeclaredMethod("handlerMethod", String.class), 0);
        MethodArgumentNotValidException invalidBody =
                new MethodArgumentNotValidException(parameter, new BeanPropertyBindingResult(new Object(), "request"));

        ResponseEntity<ErrorResponse> response = handler.onInvalidBody(invalidBody);

        assertMapping(response, 400, "Requête invalide");
    }

    @Test
    @DisplayName("an invalid request is answered with 400")
    void mapsInvalidRequest() {
        ResponseEntity<ErrorResponse> response =
                handler.onInvalidRequest(new InvalidRequestException("Le titre est obligatoire"));

        assertMapping(response, 400, "Le titre est obligatoire");
    }

    @Test
    @DisplayName("invalid points are answered with 400")
    void mapsInvalidGrade() {
        ResponseEntity<ErrorResponse> response =
                handler.onInvalidGrade(new InvalidGradeException(new BigDecimal("20")));

        assertMapping(response, 400, "Les points doivent être entre 0 et 20.0");
    }

    @Test
    @DisplayName("starting an exercise without countdown is answered with 400")
    void mapsExerciseNotTimed() {
        ResponseEntity<ErrorResponse> response = handler.onExerciseNotTimed(new ExerciseNotTimedException(7));

        assertMapping(response, 400, "Cet exercice n'est pas minuté");
    }

    @Test
    @DisplayName("an unknown submission is answered with 404")
    void mapsUnknownSubmission() {
        ResponseEntity<ErrorResponse> response = handler.onUnknownSubmission(new SubmissionNotFoundException(9999));

        assertMapping(response, 404, "Soumission introuvable");
    }

    @Test
    @DisplayName("an unknown student is answered with 404")
    void mapsUnknownStudent() {
        ResponseEntity<ErrorResponse> response = handler.onUnknownStudent(new StudentNotFoundException(9999));

        assertMapping(response, 404, "Étudiant introuvable");
    }

    @Test
    @DisplayName("an unknown exercise is answered with 404")
    void mapsUnknownExercise() {
        ResponseEntity<ErrorResponse> response = handler.onUnknownExercise(new ExerciseNotFoundException(9999));

        assertMapping(response, 404, "Exercice introuvable");
    }

    @Test
    @DisplayName("a duplicate submission is answered with 409")
    void mapsDuplicateSubmission() {
        ResponseEntity<ErrorResponse> response = handler.onDuplicateSubmission(new DuplicateSubmissionException());

        assertMapping(response, 409, "Cet étudiant a déjà soumis cet exercice");
    }

    @Test
    @DisplayName("a timed exercise not started is answered with 422")
    void mapsExerciseNotStarted() {
        ResponseEntity<ErrorResponse> response = handler.onExerciseNotStarted(new ExerciseNotStartedException(42));

        assertMapping(response, 422,
                "Cet exercice est minuté : démarrez-le avec POST /exercises/42/start avant de soumettre");
    }

    @Test
    @DisplayName("an expired timed exercise is answered with 422")
    void mapsExpiredExercise() {
        ExerciseTimeExpiredException expired =
                new ExerciseTimeExpiredException(30, LocalDateTime.of(2026, 11, 10, 9, 0));

        ResponseEntity<ErrorResponse> response = handler.onExpiredExercise(expired);

        assertMapping(response, 422, expired.getMessage());
    }

    @Test
    @DisplayName("an unexpected failure is logged with its cause and answered generically with 500")
    void mapsUnexpectedFailure() {
        IllegalStateException failure = new IllegalStateException("database password leaked");

        ResponseEntity<ErrorResponse> response = handler.onUnexpectedFailure(failure);

        assertMapping(response, 500, "Erreur interne du serveur");
        assertThat(response.getBody().error()).doesNotContain("database password leaked");
        assertThat(loggedEvents.list).hasSize(1);
        ILoggingEvent event = loggedEvents.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.ERROR);
        assertThat(event.getThrowableProxy()).isNotNull();
        assertThat(event.getThrowableProxy().getMessage()).isEqualTo("database password leaked");
    }

    @Test
    @DisplayName("the advice answers an unexpected controller failure with the generic JSON shape")
    void translatesUnexpectedControllerFailureThroughMvc() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new FailingController())
                .setControllerAdvice(handler)
                .build();

        mockMvc.perform(get("/test/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("Erreur interne du serveur"))
                .andExpect(content().json("""
                        {"error": "Erreur interne du serveur"}"""));
    }

    private void assertMapping(ResponseEntity<ErrorResponse> response, int status, String message) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody()).isEqualTo(new ErrorResponse(message));
    }

    @SuppressWarnings("unused")
    private void handlerMethod(String value) {
    }

    @RestController
    private static final class FailingController {

        @GetMapping("/test/unexpected")
        void fail() {
            throw new IllegalStateException("secret internal detail");
        }
    }
}
