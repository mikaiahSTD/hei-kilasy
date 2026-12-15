package hei.school.service;

import java.util.List;

import hei.school.domain.StudentExercise;

/**
 * What the students did with the exercises of the school.
 *
 * <p>This interface is the part of the storage the transcript needs: the exercises of the school
 * and what one student did with them.
 */
public interface StudentSubmissions {

    /**
     * Lists the exercises of the school with what the student did with them.
     *
     * @param studentId the student whose exercises are listed
     * @return one entry per exercise of the school
     */
    List<StudentExercise> findByStudent(long studentId);
}
