package hei.school.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import hei.school.domain.ExportedGrade;
import hei.school.domain.FixedDeadline;
import hei.school.domain.Grades;

import org.springframework.stereotype.Service;

/**
 * The grades export of the registrar's office (opened in Excel, semicolon separator).
 */
@Service
public class GradesExportService {

    private static final String HEADER =
            "reference;etudiant;email;promotion;exercice;echeance;soumis_le;en_retard;note_sur_20";

    private static final DateTimeFormatter SUBMITTED_AT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ExportedGrades gradesExportRepository;

    public GradesExportService(ExportedGrades gradesExportRepository) {
        this.gradesExportRepository = gradesExportRepository;
    }

    public String exportAsCsv() {
        List<ExportedGrade> exportedGrades = gradesExportRepository.findAll();

        StringBuilder csv = new StringBuilder(HEADER).append('\n');
        for (ExportedGrade exportedGrade : exportedGrades) {
            csv.append(rowOf(exportedGrade)).append('\n');
        }
        return csv.toString();
    }

    private String rowOf(ExportedGrade exportedGrade) {
        FixedDeadline window = new FixedDeadline(exportedGrade.deadline());
        return exportedGrade.reference() + ';'
                + exportedGrade.studentName() + ';'
                + exportedGrade.email() + ';'
                + exportedGrade.cohort() + ';'
                + exportedGrade.exerciseTitle() + ';'
                + (exportedGrade.deadline() == null ? "" : exportedGrade.deadline()) + ';'
                + formatSubmittedAt(exportedGrade.submittedAt()) + ';'
                + (window.isLate(exportedGrade.submittedAt()) ? "oui" : "non") + ';'
                + noteOf(exportedGrade, window);
    }

    /** The grade of the submission formatted for the CSV, empty when it is not graded yet. */
    private String noteOf(ExportedGrade exportedGrade, FixedDeadline window) {
        if (exportedGrade.rawPoints() == null) {
            return "";
        }
        BigDecimal grade = Grades.applyPenalty(
                Grades.gradeOutOf20(exportedGrade.rawPoints(), exportedGrade.maxPoints()),
                window.penaltyRate(exportedGrade.submittedAt()));
        return grade.toPlainString().replace('.', ',');
    }

    /**
     * Writes a moment the way the registrar's file has always written it: the date and the time,
     * then a dot and the fractional seconds trimmed of trailing zeros (at least {@code 0}).
     */
    private String formatSubmittedAt(LocalDateTime submittedAt) {
        String fraction = String.format(Locale.ROOT, "%09d", submittedAt.getNano()).replaceAll("0+$", "");
        return submittedAt.format(SUBMITTED_AT_FORMAT) + '.' + (fraction.isEmpty() ? "0" : fraction);
    }
}
