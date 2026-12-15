package hei.school.service;

import java.util.List;

import hei.school.domain.Student;

import org.springframework.stereotype.Service;

/**
 * The students of the school, as the API lists them.
 */
@Service
public class StudentService {

    private final Students studentRepository;

    public StudentService(Students studentRepository) {
        this.studentRepository = studentRepository;
    }

    /**
     * Lists the students of the school, by name.
     *
     * @return the students
     */
    public List<Student> list() {
        return studentRepository.findAll();
    }
}
