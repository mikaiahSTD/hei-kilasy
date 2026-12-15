package hei.school;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Characterization of the grading endpoint (teacher side): status codes, JSON body, validation
 * errors, late penalty and notification.
 */
@AutoConfigureMockMvc
@Transactional
class GradingEndpointCharacterizationTest extends PostgresIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("grading a submission returns the grade out of 20")
    void gradesSubmission() throws Exception {
        mockMvc.perform(put("/submissions/1/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"points": 16, "feedback": "Correct"}"""))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"id": 1, "rawPoints": 16.0, "maxPoints": 20.0, "grade": 16.0, "late": false, "feedback": "Correct"}""",
                        true));
    }

    @Test
    @DisplayName("grading a submission saves the points and the feedback")
    void savesTheGrade() throws Exception {
        mockMvc.perform(put("/submissions/1/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"points": 12, "feedback": "À revoir"}"""))
                .andExpect(status().isOk());

        assertThat(rawPointsOf(1)).isEqualByComparingTo("12");
        assertThat(feedbackOf(1)).isEqualTo("À revoir");
    }

    @Test
    @DisplayName("a late submission keeps half of the grade when the penalty is capped")
    void appliesTheCappedLatePenalty() throws Exception {
        mockMvc.perform(put("/submissions/4/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"points": 16}"""))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"id": 4, "rawPoints": 16.0, "maxPoints": 20.0, "grade": 8.0, "late": true, "feedback": null}""",
                        true));
    }

    @Test
    @DisplayName("a submission one day late loses 10 % of the grade")
    void appliesTheLatePenalty() throws Exception {
        mockMvc.perform(put("/submissions/2/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"points": 16}"""))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"id": 2, "rawPoints": 16.0, "maxPoints": 20.0, "grade": 14.4, "late": true, "feedback": null}""",
                        true));
    }

    @Test
    @DisplayName("the points are converted from the scale of the exercise")
    void convertsPointsToTheGradeScale() throws Exception {
        mockMvc.perform(put("/submissions/9/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"points": 27.5}"""))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"id": 9, "rawPoints": 27.5, "maxPoints": 40.0, "grade": 13.8, "late": false, "feedback": null}""",
                        true));
    }

    @Test
    @DisplayName("the points are required")
    void rejectsMissingPoints() throws Exception {
        mockMvc.perform(put("/submissions/1/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error": "points est obligatoire"}""", true));
    }

    @Test
    @DisplayName("the points cannot be negative")
    void rejectsNegativePoints() throws Exception {
        mockMvc.perform(put("/submissions/1/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"points": -1}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error": "Les points doivent être entre 0 et 20.0"}""", true));
    }

    @Test
    @DisplayName("the points cannot exceed the scale of the exercise")
    void rejectsTooManyPoints() throws Exception {
        mockMvc.perform(put("/submissions/1/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"points": 21}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error": "Les points doivent être entre 0 et 20.0"}""", true));
    }

    @Test
    @DisplayName("grading an unknown submission returns 404")
    void rejectsUnknownSubmission() throws Exception {
        mockMvc.perform(put("/submissions/9999/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"points": 10}"""))
                .andExpect(status().isNotFound())
                .andExpect(content().json("""
                        {"error": "Soumission introuvable"}""", true));
    }

    @Test
    @DisplayName("the student is notified by email")
    void notifiesTheStudentByEmail() throws Exception {
        mockMvc.perform(put("/submissions/1/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"points": 16, "feedback": "Correct"}"""))
                .andExpect(status().isOk());

        ArgumentCaptor<SimpleMailMessage> message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(message.capture());

        assertThat(message.getValue().getTo()).containsExactly("alice@etu.kilasy.test");
        assertThat(message.getValue().getSubject()).isEqualTo("Kilasy : nouvelle note pour Tri à bulles");
        assertThat(message.getValue().getText())
                .contains("Bonjour Alice,")
                .contains("Ta note pour « Tri à bulles » est disponible : 16.0/20.")
                .contains("Commentaire de l'enseignant : Correct");
    }

    @Test
    @DisplayName("the grading succeeds even when the notification fails")
    void keepsTheGradeWhenTheNotificationFails() throws Exception {
        doThrow(new MailSendException("SMTP server unreachable"))
                .when(mailSender).send(any(SimpleMailMessage.class));

        mockMvc.perform(put("/submissions/1/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"points": 16}"""))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"id": 1, "rawPoints": 16.0, "maxPoints": 20.0, "grade": 16.0, "late": false, "feedback": null}""",
                        true));

        assertThat(rawPointsOf(1)).isEqualByComparingTo("16");
    }

    @Test
    @DisplayName("a body whose fields have the wrong type is rejected")
    void rejectsABodyOfTheWrongType() throws Exception {
        mockMvc.perform(put("/submissions/1/grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"points": "beaucoup"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error": "Le corps de la requête est invalide"}""", true));
    }

    private BigDecimal rawPointsOf(long submissionId) {
        return jdbcTemplate.queryForObject(
                "SELECT raw_points FROM submission WHERE id = ?", BigDecimal.class, submissionId);
    }

    private String feedbackOf(long submissionId) {
        return jdbcTemplate.queryForObject(
                "SELECT feedback FROM submission WHERE id = ?", String.class, submissionId);
    }
}
