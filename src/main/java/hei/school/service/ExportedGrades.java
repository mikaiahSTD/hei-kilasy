package hei.school.service;

import java.util.List;

import hei.school.domain.ExportedGrade;

/**
 * The grades of the registrar's export.
 */
public interface ExportedGrades {

    /**
     * Lists the submissions of the students with their exercise, for the registrar's export.
     *
     * @return the submissions to export
     */
    List<ExportedGrade> findAll();
}
