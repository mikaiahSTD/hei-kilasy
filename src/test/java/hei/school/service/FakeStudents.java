package hei.school.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import hei.school.domain.Student;

/**
 * The students, kept in memory instead of in the database.
 *
 * <p>It replaces the student storage in the tests of the business rules.
 */
final class FakeStudents implements Students {

    private final List<Student> students = new ArrayList<>();

    void give(Student student) {
        students.add(student);
    }

    @Override
    public List<Student> findAll() {
        return List.copyOf(students);
    }

    @Override
    public Optional<Student> findById(long studentId) {
        return students.stream().filter(student -> student.id() == studentId).findFirst();
    }

    @Override
    public boolean existsById(long studentId) {
        return students.stream().anyMatch(student -> student.id() == studentId);
    }
}
