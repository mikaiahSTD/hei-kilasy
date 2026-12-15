package hei.school;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Characterization of the CSV export of the grades (registrar side).
 */
@AutoConfigureMockMvc
class CsvExportCharacterizationTest extends PostgresIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    @DisplayName("the export starts with the header of the registrar file")
    void exportsTheHeader() throws Exception {
        mockMvc.perform(get("/exports/grades.csv"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/csv")))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"notes-kilasy.csv\""));
    }

    @Test
    @DisplayName("the export has one line per submission")
    void exportsOneLinePerSubmission() throws Exception {
        List<String> lines = csvLines();

        assertThat(lines.get(0))
                .isEqualTo("reference;etudiant;email;promotion;exercice;echeance;soumis_le;en_retard;note_sur_20");
        assertThat(lines).hasSize(13);
    }

    @Test
    @DisplayName("the export writes the grade of a graded submission")
    void exportsTheGrade() throws Exception {
        assertThat(noteOf("STD24001", "Tri à bulles")).isEqualTo("16,0");
        assertThat(noteOf("STD24002", "Tri à bulles")).isEqualTo("14,4");
    }

    @Test
    @DisplayName("the export writes no grade for a submission that is not graded yet")
    void exportsNoGradeForUngradedSubmissions() throws Exception {
        assertThat(noteOf("STD24006", "Tri à bulles")).isEmpty();
        assertThat(noteOf("STD24006", "Requêtes SQL avec jointures")).isEmpty();
    }

    @Test
    @DisplayName("the export rounds the grade half-up to one decimal, like the transcript")
    void roundsTheGradeHalfUp() throws Exception {
        // 27.5 out of 40 is 13.75: the export rounds it to 13.8, like the transcript.
        assertThat(noteOf("STD24005", "Requêtes SQL avec jointures")).isEqualTo("13,8");
    }

    @Test
    @DisplayName("the export applies the penalty of a late submission")
    void exportsThePenalizedGradeOfALateSubmission() throws Exception {
        // 16 out of 20 submitted 3 days late: 16 - 30 % = 11.2.
        assertThat(noteOf("STD24003", "Tri à bulles")).isEqualTo("11,2");
    }

    @Test
    @DisplayName("the export tells whether a submission is late")
    void exportsTheLateFlag() throws Exception {
        assertThat(rowOf("STD24001", "Tri à bulles")[7]).isEqualTo("non");
        assertThat(rowOf("STD24002", "Tri à bulles")[7]).isEqualTo("oui");
    }

    @Test
    @DisplayName("the export writes the deadline and the submission date as the registrar's file does")
    void exportsTheDates() throws Exception {
        String[] row = rowOf("STD24001", "Tri à bulles");

        assertThat(row[5]).isEqualTo("2026-11-10");
        assertThat(row[6]).isEqualTo("2026-11-09 18:00:00.0");
    }

    private List<String> csvLines() throws Exception {
        String csv = mockMvc.perform(get("/exports/grades.csv"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return Arrays.stream(csv.split("\n")).toList();
    }

    private String[] rowOf(String reference, String exercise) throws Exception {
        return csvLines().stream()
                .filter(line -> line.startsWith(reference + ";"))
                .filter(line -> line.split(";", -1)[4].equals(exercise))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No line for " + reference + " / " + exercise))
                .split(";", -1);
    }

    private String noteOf(String reference, String exercise) throws Exception {
        return rowOf(reference, exercise)[8];
    }
}
