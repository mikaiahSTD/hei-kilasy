package hei.school.web;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import hei.school.domain.InvalidGradeException;
import hei.school.domain.InvalidRequestException;
import hei.school.service.ExerciseService;
import hei.school.service.GradingService;
import hei.school.service.SubmissionService;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.SpringValidatorAdapter;

/**
 * The request records reject malformed input at the web boundary; business rules still reach the
 * services and their domain exceptions.
 */
class RequestValidationTest {

    private final ExerciseService exerciseService = mock(ExerciseService.class);
    private final SubmissionService submissionService = mock(SubmissionService.class);
    private final GradingService gradingService = mock(GradingService.class);
    private final ValidatorFactory validatorFactory = Validation.buildDefaultValidatorFactory();
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new ExerciseController(exerciseService),
                        new SubmissionController(submissionService),
                        new GradingController(gradingService))
                .setControllerAdvice(new ApiExceptionHandler())
                .setValidator(new SpringValidatorAdapter(validatorFactory.getValidator()))
                .build();
    }

    @AfterEach
    void tearDown() {
        validatorFactory.close();
    }

    @Test
    @DisplayName("a blank title is rejected at the boundary before the service")
    void rejectsBlankTitle() throws Exception {
        expectBadRequest("/exercises", """
                {"title": "  ", "deadline": "2027-03-01"}""", "Le titre est obligatoire");

        verifyNoInteractions(exerciseService);
    }

    @Test
    @DisplayName("a malformed deadline format is rejected at the boundary before the service")
    void rejectsMalformedDeadlineFormat() throws Exception {
        expectBadRequest("/exercises", """
                {"title": "Titre", "deadline": "01/03/2027"}""",
                "L'échéance doit être au format AAAA-MM-JJ");

        verifyNoInteractions(exerciseService);
    }

    @Test
    @DisplayName("a non-positive duration is rejected at the boundary before the service")
    void rejectsNonPositiveDuration() throws Exception {
        expectBadRequest("/exercises", """
                {"title": "Titre", "durationMinutes": 0}""", "La durée doit être positive");

        verifyNoInteractions(exerciseService);
    }

    @Test
    @DisplayName("a non-positive scale is rejected at the boundary before the service")
    void rejectsNonPositiveScale() throws Exception {
        expectBadRequest("/exercises", """
                {"title": "Titre", "deadline": "2027-03-01", "maxPoints": 0}""",
                "Le barème doit être positif");

        verifyNoInteractions(exerciseService);
    }

    @Test
    @DisplayName("starting an exercise without student is rejected at the boundary")
    void rejectsStartWithoutStudent() throws Exception {
        mockMvc.perform(post("/exercises/1/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("studentId est obligatoire"));

        verifyNoInteractions(exerciseService);
    }

    @Test
    @DisplayName("submitting without student is rejected at the boundary")
    void rejectsSubmissionWithoutStudent() throws Exception {
        mockMvc.perform(post("/exercises/1/submissions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("studentId est obligatoire"));

        verifyNoInteractions(submissionService);
    }

    @Test
    @DisplayName("grading without points is rejected at the boundary")
    void rejectsGradingWithoutPoints() throws Exception {
        mockMvc.perform(put("/submissions/1/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("points est obligatoire"));

        verifyNoInteractions(gradingService);
    }

    @Test
    @DisplayName("the points range stays a business rule decided by the grading service")
    void leavesPointsRangeToTheGradingService() throws Exception {
        when(gradingService.grade(1, -1.0, null))
                .thenThrow(new InvalidGradeException(new BigDecimal("20")));

        mockMvc.perform(put("/submissions/1/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"points": -1}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Les points doivent être entre 0 et 20.0"));

        verify(gradingService).grade(1, -1.0, null);
    }

    @Test
    @DisplayName("the future deadline stays a business rule decided by the exercise service")
    void leavesFutureDeadlineToTheExerciseService() throws Exception {
        when(exerciseService.publish("Titre", null, "2020-01-01", null, null, null))
                .thenThrow(new InvalidRequestException("L'échéance doit être dans le futur"));

        mockMvc.perform(post("/exercises")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Titre", "deadline": "2020-01-01"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("L'échéance doit être dans le futur"));

        verify(exerciseService).publish("Titre", null, "2020-01-01", null, null, null);
    }

    private void expectBadRequest(String path, String body, String expectedError) throws Exception {
        mockMvc.perform(post(path)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(expectedError));
    }
}
