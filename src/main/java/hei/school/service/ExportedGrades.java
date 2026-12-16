package hei.school.service;

import java.util.List;

import hei.school.domain.ExportedGrade;

public interface ExportedGrades {

    /**
     * Returns one entry per submission, ordered by student name then exercise deadline.
     */
    List<ExportedGrade> findAll();
}
