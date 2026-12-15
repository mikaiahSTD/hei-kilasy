package hei.school;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.ObjectMapper;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Characterization of the exercise creation (deadline parsing and its error cases) and of the
 * timed exercises (countdown).
 */
@AutoConfigureMockMvc
@Transactional
class ExerciseCharacterizationTest extends PostgresIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ObjectMapper objectMapper;

    @Test
    @DisplayName("a teacher creates an exercise with a deadline")
    void createsAnExercise() throws Exception {
        mockMvc.perform(post("/exercises")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Recherche dichotomique", "maxPoints": 20, "deadline": "2027-03-01"}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.title").value("Recherche dichotomique"))
                .andExpect(jsonPath("$.maxPoints").value(20.0))
                .andExpect(jsonPath("$.deadline").value("2027-03-01"))
                .andExpect(jsonPath("$.durationMinutes").doesNotExist());
    }

    @Test
    @DisplayName("the title is required")
    void rejectsExerciseWithoutTitle() throws Exception {
        mockMvc.perform(post("/exercises")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"deadline": "2027-03-01"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error": "Le titre est obligatoire"}""", true));
    }

    @Test
    @DisplayName("an exercise needs a deadline or a duration")
    void rejectsExerciseWithoutDeadlineAndDuration() throws Exception {
        mockMvc.perform(post("/exercises")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Sans échéance"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error": "Il faut une échéance (format AAAA-MM-JJ), une durée en minutes, ou les deux"}""",
                        true));
    }

    @Test
    @DisplayName("the deadline must be written as AAAA-MM-JJ")
    void rejectsMalformedDeadline() throws Exception {
        mockMvc.perform(post("/exercises")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Mauvaise date", "deadline": "01/03/2027"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error": "L'échéance doit être au format AAAA-MM-JJ"}""", true));
    }

    @Test
    @DisplayName("current behavior: a deadline that is not a string is reported as a malformed date")
    void currentBehaviorReportsANonStringDeadlineAsAMalformedDate() throws Exception {
        mockMvc.perform(post("/exercises")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Date numérique", "deadline": 20270301}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error": "L'échéance doit être au format AAAA-MM-JJ"}""", true));
    }

    @Test
    @DisplayName("a body whose fields have the wrong type is rejected")
    void rejectsABodyOfTheWrongType() throws Exception {
        mockMvc.perform(post("/exercises")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Durée textuelle", "durationMinutes": "longtemps"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error": "Le corps de la requête est invalide"}""", true));
    }

    @Test
    @DisplayName("the deadline must be in the future")
    void rejectsPastDeadline() throws Exception {
        mockMvc.perform(post("/exercises")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Deadline passée", "deadline": "2020-01-01"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error": "L'échéance doit être dans le futur"}""", true));
    }

    @Test
    @DisplayName("the duration must be positive")
    void rejectsNegativeDuration() throws Exception {
        mockMvc.perform(post("/exercises")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Durée négative", "durationMinutes": 0}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error": "La durée doit être positive"}""", true));
    }

    @Test
    @DisplayName("the scale of the exercise must be positive")
    void rejectsNegativeScale() throws Exception {
        mockMvc.perform(post("/exercises")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Barème négatif", "deadline": "2027-03-01", "maxPoints": 0}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error": "Le barème doit être positif"}""", true));
    }

    @Test
    @DisplayName("an exercise that is not timed cannot be started")
    void rejectsStartOfANonTimedExercise() throws Exception {
        mockMvc.perform(post("/exercises/1/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": 1}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"error": "Cet exercice n'est pas minuté"}""", true));
    }

    @Test
    @DisplayName("starting a timed exercise gives the student its countdown")
    void startsATimedExercise() throws Exception {
        long exerciseId = insertTimedExercise(30);

        mockMvc.perform(post("/exercises/" + exerciseId + "/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": 1}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.exerciseId").value(exerciseId))
                .andExpect(jsonPath("$.studentId").value(1))
                .andExpect(jsonPath("$.startedAt").isNotEmpty())
                .andExpect(jsonPath("$.durationMinutes").value(30))
                .andExpect(jsonPath("$.endsAt").isNotEmpty());
    }

    @Test
    @DisplayName("starting a timed exercise twice keeps the first start")
    void startsATimedExerciseOnlyOnce() throws Exception {
        long exerciseId = insertTimedExercise(30);

        String firstStart = mockMvc.perform(post("/exercises/" + exerciseId + "/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": 1}"""))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String secondStart = mockMvc.perform(post("/exercises/" + exerciseId + "/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": 1}"""))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // The second answer comes from the database: the timestamp is stored with microseconds.
        assertThat(objectMapper.readTree(secondStart).get("startedAt").asText().substring(0, 19))
                .isEqualTo(objectMapper.readTree(firstStart).get("startedAt").asText().substring(0, 19));
    }

    @Test
    @DisplayName("a timed exercise cannot be submitted before it is started")
    void rejectsSubmissionBeforeTheCountdownStarts() throws Exception {
        long exerciseId = insertTimedExercise(30);

        mockMvc.perform(post("/exercises/" + exerciseId + "/submissions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": 1, "content": "public class Solution {}"}"""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().json("""
                        {"error": "Cet exercice est minuté : démarrez-le avec POST /exercises/%d/start avant de soumettre"}"""
                        .formatted(exerciseId), true));
    }

    @Test
    @DisplayName("a timed exercise cannot be submitted once the time is over")
    void rejectsSubmissionAfterTheCountdownIsOver() throws Exception {
        long exerciseId = insertTimedExercise(30);
        LocalDateTime expiredStart = LocalDateTime.now().minusHours(2);
        jdbcTemplate.update("INSERT INTO exercise_start (exercise_id, student_id, started_at) VALUES (?, ?, ?)",
                exerciseId, 1, Timestamp.valueOf(expiredStart));

        mockMvc.perform(post("/exercises/" + exerciseId + "/submissions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentId": 1, "content": "public class Solution {}"}"""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value(
                        org.hamcrest.Matchers.startsWith("Temps écoulé : l'exercice durait 30 minutes et a été démarré à ")));
    }

    @Test
    @DisplayName("the list of exercises keeps its fields")
    void listsTheExercises() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/exercises"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].title").value("Tri à bulles"))
                .andExpect(jsonPath("$[0].maxPoints").value(20.0))
                .andExpect(jsonPath("$[0].deadline").value("2026-11-10"))
                .andExpect(jsonPath("$[0].durationMinutes").doesNotExist());
    }

    private long insertTimedExercise(int durationMinutes) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO exercise (teacher_id, title, description, max_points, deadline, duration_minutes) "
                        + "VALUES (1, 'Exercice minuté', 'Compte à rebours', 20, ?, ?) RETURNING id",
                Long.class, Date.valueOf(LocalDate.now().plusDays(1)), durationMinutes);
        assertThat(id).isNotNull();
        return id;
    }
}
