package hei.school.service;

import java.util.List;
import java.util.Optional;

import hei.school.domain.Student;

public interface Students {

    /**
     * Lists the students of the school, by name.
     */
    List<Student> findAll();

    /**
     * @return the student, empty when it does not exist
     */
    Optional<Student> findById(long studentId);

    boolean existsById(long studentId);
}
