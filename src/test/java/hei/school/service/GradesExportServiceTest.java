package hei.school.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import hei.school.domain.ExportedGrade;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests of the grades export of the registrar: no database and no Spring context.
 */
class GradesExportServiceTest {

    private static final ExportedGrade GRADED_ON_TIME = new ExportedGrade(
            "STD24001", "Alice", "alice@etu.kilasy.test", "L3-A", "Tri à bulles",
            LocalDate.of(2026, 11, 10), LocalDateTime.of(2026, 11, 9, 18, 0),
            new BigDecimal("16"), new BigDecimal("20"));

    private static final ExportedGrade GRADED_LATE = new ExportedGrade(
            "STD24002", "Bob", "bob@etu.kilasy.test", "L3-A", "Tri à bulles",
            LocalDate.of(2026, 11, 10), LocalDateTime.of(2026, 11, 11, 2, 0),
            new BigDecimal("16"), new BigDecimal("20"));

    private static final ExportedGrade NOT_GRADED = new ExportedGrade(
            "STD24003", "Clara", "clara@etu.kilasy.test", "L3-A", "Tri à bulles",
            LocalDate.of(2026, 11, 10), LocalDateTime.of(2026, 11, 10, 23, 30),
            null, new BigDecimal("20"));

    private final GradesExportService exportService =
            new GradesExportService(() -> List.of(GRADED_ON_TIME, GRADED_LATE, NOT_GRADED));

    @Test
    @DisplayName("the export starts with the header of the registrar file")
    void exportsTheHeader() {
        List<String> lines = lines();

        assertThat(lines.get(0))
                .isEqualTo("reference;etudiant;email;promotion;exercice;echeance;soumis_le;en_retard;note_sur_20");
        assertThat(lines).hasSize(4);
    }

    @Test
    @DisplayName("the export writes the grade of a graded submission")
    void exportsTheGrade() {
        assertThat(rowOf(0)[8]).isEqualTo("16,0");
    }

    @Test
    @DisplayName("the export applies the penalty of a late submission")
    void exportsThePenalizedGrade() {
        assertThat(rowOf(1)[8]).isEqualTo("14,4");
    }

    @Test
    @DisplayName("the export writes no grade for a submission that is not graded yet")
    void exportsNoGradeForUngradedSubmissions() {
        assertThat(rowOf(2)[8]).isEmpty();
    }

    @Test
    @DisplayName("the export tells whether a submission is late")
    void exportsTheLateFlag() {
        assertThat(rowOf(0)[7]).isEqualTo("non");
        assertThat(rowOf(1)[7]).isEqualTo("oui");
    }

    @Test
    @DisplayName("the export writes the dates the way the registrar's file does")
    void exportsTheDates() {
        assertThat(rowOf(0)[5]).isEqualTo("2026-11-10");
        assertThat(rowOf(0)[6]).isEqualTo("2026-11-09 18:00:00.0");
    }

    private List<String> lines() {
        return List.of(exportService.exportAsCsv().split("\n"));
    }

    private String[] rowOf(int index) {
        return lines().get(index + 1).split(";", -1);
    }
}
