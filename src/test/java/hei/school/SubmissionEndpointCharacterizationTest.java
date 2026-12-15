package hei.school;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.sql.Date;
import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Characterization of the student side: submission of an exercise and reading of a submission.
 */
@AutoConfigureMockMvc
@Transactional
class SubmissionEndpointCharacterizationTest extends PostgresIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("a student submits an exercise")
    void submitsAnExercise() throws Exception {
        long exerciseId = insertExerciseWithDeadline(LocalDate.now().plusDays(30));

        String body = mockMvc.perform(post("/exercises/" + exerciseId + "/submissions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": 5, "content": "public class Solution {}"}"""))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        JsonNode json = objectMapper.readTree(body);
        assertThat(json.propertyNames()).containsExactlyInAnyOrder("id", "submittedAt", "late", "message");
        assertThat(json.get("id").asLong()).isPositive();
        assertThat(json.get("submittedAt").asText()).isNotBlank();
        assertThat(json.get("late").asBoolean()).isFalse();
        assertThat(json.get("message").asText()).isEqualTo("Soumission enregistrée");
    }

    @Test
    @DisplayName("a submission sent after the deadline day is late")
    void submitsALateExercise() throws Exception {
        long exerciseId = insertExerciseWithDeadline(LocalDate.now().minusDays(10));

        String body = mockMvc.perform(post("/exercises/" + exerciseId + "/submissions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": 5, "content": "public class Solution {}"}"""))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        JsonNode json = objectMapper.readTree(body);
        assertThat(json.get("late").asBoolean()).isTrue();
        assertThat(json.get("message").asText()).isEqualTo("Soumission enregistrée, mais en retard");
    }

    @Test
    @DisplayName("the student identifier is required")
    void rejectsSubmissionWithoutStudent() throws Exception {
        mockMvc.perform(post("/exercises/1/submissions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error": "studentId est obligatoire"}""", true));
    }

    @Test
    @DisplayName("a submission needs code or a repository link")
    void rejectsEmptySubmission() throws Exception {
        mockMvc.perform(post("/exercises/1/submissions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": 5}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error": "Il faut du code ou un lien vers un dépôt GitHub"}""", true));
    }

    @Test
    @DisplayName("the repository link must point to GitHub")
    void rejectsNonGithubLink() throws Exception {
        mockMvc.perform(post("/exercises/1/submissions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": 5, "repoUrl": "https://gitlab.com/clara/tri-bulles"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error": "Le lien doit pointer vers GitHub"}""", true));
    }

    @Test
    @DisplayName("submitting to an unknown exercise returns 404")
    void rejectsUnknownExercise() throws Exception {
        mockMvc.perform(post("/exercises/9999/submissions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": 5, "content": "public class Solution {}"}"""))
                .andExpect(status().isNotFound())
                .andExpect(content().json("""
                        {"error": "Exercice introuvable"}""", true));
    }

    @Test
    @DisplayName("submitting as an unknown student returns 404")
    void rejectsUnknownStudent() throws Exception {
        mockMvc.perform(post("/exercises/1/submissions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": 9999, "content": "public class Solution {}"}"""))
                .andExpect(status().isNotFound())
                .andExpect(content().json("""
                        {"error": "Étudiant introuvable"}""", true));
    }

    @Test
    @DisplayName("a student can only submit once per exercise")
    void rejectsDuplicateSubmission() throws Exception {
        mockMvc.perform(post("/exercises/1/submissions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": 1, "content": "public class Solution {}"}"""))
                .andExpect(status().isConflict())
                .andExpect(content().json("""
                        {"error": "Cet étudiant a déjà soumis cet exercice"}""", true));
    }

    @Test
    @DisplayName("reading a graded submission returns its grade")
    void readsAGradedSubmission() throws Exception {
        mockMvc.perform(get("/submissions/1"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "id": 1,
                          "exercise": "Tri à bulles",
                          "studentId": 1,
                          "content": "public class BubbleSort { /* ... */ }",
                          "repoUrl": null,
                          "submittedAt": "2026-11-09T18:00:00",
                          "late": false,
                          "rawPoints": 16.0,
                          "grade": 16.0,
                          "feedback": "Correct, pense à arrêter la boucle quand le tableau est trié."
                        }""", true));
    }

    @Test
    @DisplayName("reading a late submission applies the penalty")
    void readsALateSubmission() throws Exception {
        mockMvc.perform(get("/submissions/4"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "id": 4,
                          "exercise": "Tri à bulles",
                          "studentId": 4,
                          "content": "public class BubbleSort { /* ... */ }",
                          "repoUrl": null,
                          "submittedAt": "2026-11-18T15:00:00",
                          "late": true,
                          "rawPoints": 16.0,
                          "grade": 8.0,
                          "feedback": "Rendu très tardif."
                        }""", true));
    }

    @Test
    @DisplayName("reading a submission that is not graded yet returns no grade")
    void readsAnUngradedSubmission() throws Exception {
        mockMvc.perform(get("/submissions/5"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "id": 5,
                          "exercise": "Tri à bulles",
                          "studentId": 6,
                          "content": "public class BubbleSort { /* ... */ }",
                          "repoUrl": null,
                          "submittedAt": "2026-11-10T23:30:00",
                          "late": false
                        }""", true));
    }

    @Test
    @DisplayName("reading an unknown submission returns 404")
    void rejectsUnknownSubmission() throws Exception {
        mockMvc.perform(get("/submissions/9999"))
                .andExpect(status().isNotFound())
                .andExpect(content().json("""
                        {"error": "Soumission introuvable"}""", true));
    }

    private long insertExerciseWithDeadline(LocalDate deadline) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO exercise (teacher_id, title, description, max_points, deadline) "
                        + "VALUES (1, 'Exercice de test', 'Test', 20, ?) RETURNING id",
                Long.class, Date.valueOf(deadline));
        assertThat(id).isNotNull();
        return id;
    }
}
