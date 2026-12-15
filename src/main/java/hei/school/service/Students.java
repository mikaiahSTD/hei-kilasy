package hei.school.service;

import java.util.List;
import java.util.Optional;

import hei.school.domain.Student;

/**
 * The students of the school.
 */
public interface Students {

    /**
     * Lists the students of the school, by name.
     *
     * @return the students
     */
    List<Student> findAll();

    /**
     * Reads a student.
     *
     * @param studentId the student to read
     * @return the student, empty when it does not exist
     */
    Optional<Student> findById(long studentId);

    /**
     * Tells whether a student exists.
     *
     * @param studentId the student to look for
     * @return {@code true} when the student exists
     */
    boolean existsById(long studentId);
}
