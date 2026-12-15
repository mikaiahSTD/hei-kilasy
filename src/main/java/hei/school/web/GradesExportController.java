package hei.school.web;

import hei.school.service.GradesExportService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The HTTP side of the grades export of the registrar's office.
 */
@RestController
public class GradesExportController {

    private final GradesExportService gradesExportService;

    public GradesExportController(GradesExportService gradesExportService) {
        this.gradesExportService = gradesExportService;
    }

    @GetMapping("/exports/grades.csv")
    public ResponseEntity<String> export() {
        return ResponseEntity.ok()
                .header("Content-Type", "text/csv; charset=UTF-8")
                .header("Content-Disposition", "attachment; filename=\"notes-kilasy.csv\"")
                .body(gradesExportService.exportAsCsv());
    }
}
