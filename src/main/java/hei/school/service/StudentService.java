package hei.school.service;

import java.util.List;

import hei.school.domain.Student;

import org.springframework.stereotype.Service;

@Service
public class StudentService {

    private final Students studentRepository;

    public StudentService(Students studentRepository) {
        this.studentRepository = studentRepository;
    }

    /**
     * Lists the students of the school, by name.
     */
    public List<Student> list() {
        return studentRepository.findAll();
    }
}
