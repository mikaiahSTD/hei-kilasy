package hei.school;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Characterization of the grade transcript of a student (registrar and student side).
 */
@AutoConfigureMockMvc
class GradeReportCharacterizationTest extends PostgresIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Test
    @DisplayName("the transcript lists every exercise with its grade")
    void readsTheTranscript() throws Exception {
        mockMvc.perform(get("/students/1/transcript"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference").value("STD24001"))
                .andExpect(jsonPath("$.student").value("Alice"))
                .andExpect(jsonPath("$.email").value("alice@etu.kilasy.test"))
                .andExpect(jsonPath("$.cohort").value("L3-A"))
                .andExpect(jsonPath("$.average").value(16.50))
                .andExpect(jsonPath("$.exercises.length()").value(5))
                .andExpect(jsonPath("$.exercises[0].exercise").value("Tri à bulles"))
                .andExpect(jsonPath("$.exercises[0].deadline").value("2026-11-10"))
                .andExpect(jsonPath("$.exercises[0].submittedAt").value("2026-11-09T18:00:00"))
                .andExpect(jsonPath("$.exercises[0].late").value(false))
                .andExpect(jsonPath("$.exercises[0].status").value("CORRIGÉ"))
                .andExpect(jsonPath("$.exercises[0].grade").value(16.0))
                .andExpect(jsonPath("$.exercises[0].feedback")
                        .value("Correct, pense à arrêter la boucle quand le tableau est trié."))
                .andExpect(jsonPath("$.exercises[1].exercise").value("Pile et file"))
                .andExpect(jsonPath("$.exercises[1].grade").value(17.0))
                .andExpect(jsonPath("$.exercises[2].exercise").value("Requêtes SQL avec jointures"))
                .andExpect(jsonPath("$.exercises[2].grade").value(16.5));
    }

    @Test
    @DisplayName("the transcript of a graded exercise has the expected shape")
    void readsTheShapeOfAGradedLine() throws Exception {
        JsonNode line = firstLineOf(1);

        assertThat(line.propertyNames()).containsExactlyInAnyOrder(
                "exercise", "deadline", "submittedAt", "late", "status", "grade", "feedback");
    }

    @Test
    @DisplayName("the transcript of an exercise that was not submitted has no grade")
    void readsTheTranscriptOfAMissingSubmission() throws Exception {
        JsonNode line = lineOf(1, 3);

        assertThat(line.propertyNames()).containsExactlyInAnyOrder("exercise", "deadline", "status", "grade");
        assertThat(line.get("exercise").asText()).isEqualTo("API REST de réservation");
        assertThat(line.get("deadline").asText()).isEqualTo("2027-01-15");
        assertThat(line.get("grade").isNull()).isTrue();
    }

    @Test
    @DisplayName("the transcript rounds the grade half-up to one decimal")
    void roundsTheGradeHalfUp() throws Exception {
        mockMvc.perform(get("/students/5/transcript"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exercises[2].exercise").value("Requêtes SQL avec jointures"))
                .andExpect(jsonPath("$.exercises[2].grade").value(13.8));
    }

    @Test
    @DisplayName("the transcript of an unknown student returns 404")
    void rejectsUnknownStudent() throws Exception {
        mockMvc.perform(get("/students/9999/transcript"))
                .andExpect(status().isNotFound())
                .andExpect(content().json("""
                        {"error": "Étudiant introuvable"}""", true));
    }

    @Test
    @DisplayName("the list of students keeps the historical field names")
    void listsTheStudents() throws Exception {
        mockMvc.perform(get("/students"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].reference").value("STD24001"))
                .andExpect(jsonPath("$[0].full_name").value("Alice"))
                .andExpect(jsonPath("$[0].email").value("alice@etu.kilasy.test"))
                .andExpect(jsonPath("$[0].cohort").value("L3-A"));
    }

    private JsonNode firstLineOf(long studentId) throws Exception {
        return lineOf(studentId, 0);
    }

    private JsonNode lineOf(long studentId, int index) throws Exception {
        String body = mockMvc.perform(get("/students/" + studentId + "/transcript"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("exercises").get(index);
    }
}
