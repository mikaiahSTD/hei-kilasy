package hei.school.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import hei.school.domain.ExportedGrade;
import hei.school.domain.Grades;
import hei.school.domain.Lateness;
import hei.school.persistence.JdbcGradesExportRepository;

import org.springframework.stereotype.Service;

/**
 * The grades export of the registrar's office (opened in Excel, semicolon separator).
 */
@Service
public class GradesExportService {

    private static final String HEADER =
            "reference;etudiant;email;promotion;exercice;echeance;soumis_le;en_retard;note_sur_20";

    private static final DateTimeFormatter SUBMITTED_AT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final JdbcGradesExportRepository gradesExportRepository;

    public GradesExportService(JdbcGradesExportRepository gradesExportRepository) {
        this.gradesExportRepository = gradesExportRepository;
    }

    /**
     * Builds the grades file of the registrar's office.
     *
     * @return the content of the CSV file
     */
    public String exportAsCsv() {
        List<ExportedGrade> exportedGrades = gradesExportRepository.findAll();

        StringBuilder csv = new StringBuilder(HEADER).append('\n');
        for (ExportedGrade exportedGrade : exportedGrades) {
            csv.append(rowOf(exportedGrade)).append('\n');
        }
        return csv.toString();
    }

    private String rowOf(ExportedGrade exportedGrade) {
        return exportedGrade.reference() + ';'
                + exportedGrade.studentName() + ';'
                + exportedGrade.email() + ';'
                + exportedGrade.cohort() + ';'
                + exportedGrade.exerciseTitle() + ';'
                + (exportedGrade.deadline() == null ? "" : exportedGrade.deadline()) + ';'
                + formatSubmittedAt(exportedGrade.submittedAt()) + ';'
                + (Lateness.isLate(exportedGrade.deadline(), exportedGrade.submittedAt()) ? "oui" : "non") + ';'
                + noteOf(exportedGrade);
    }

    /** The grade of the submission, empty when it is not graded yet. */
    private String noteOf(ExportedGrade exportedGrade) {
        if (exportedGrade.rawPoints() == null) {
            return "";
        }
        BigDecimal grade = Grades.applyPenalty(
                Grades.gradeOutOf20(exportedGrade.rawPoints(), exportedGrade.maxPoints()),
                Lateness.penaltyRate(exportedGrade.deadline(), exportedGrade.submittedAt()));
        return grade.toPlainString().replace('.', ',');
    }

    /**
     * Writes a moment the way the registrar's file has always written it: the date and the time
     * of the database, with the fraction of a second when there is one.
     */
    private String formatSubmittedAt(LocalDateTime submittedAt) {
        String fraction = String.format(Locale.ROOT, "%09d", submittedAt.getNano()).replaceAll("0+$", "");
        return submittedAt.format(SUBMITTED_AT_FORMAT) + '.' + (fraction.isEmpty() ? "0" : fraction);
    }
}
