package hei.school.service;

import hei.school.domain.Grade;
import hei.school.domain.Student;

/**
 * A channel that tells a student that a grade has been published.
 *
 * <p>This interface is written in the vocabulary of the business: it speaks of a student and of a
 * grade, and knows nothing of the mail server, of the SMS provider or of any other channel.
 */
public interface GradeNotifier {

    /**
     * Tells the student that a grade has been published.
     *
     * @param student the student to notify
     * @param grade the published grade
     */
    void gradePublished(Student student, Grade grade);
}
