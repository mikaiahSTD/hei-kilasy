package hei.school.notification;

import hei.school.domain.Grade;
import hei.school.domain.Student;
import hei.school.service.GradeNotifier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Notifies a student of a published grade by SMS.
 *
 * <p>The SMS provider is not chosen yet: the message is only written to the logs.
 */
@Component
@Order(2)
public class SmsGradeNotifier implements GradeNotifier {

    private static final Logger LOGGER = LoggerFactory.getLogger(SmsGradeNotifier.class);

    /**
     * Writes the grade of an exercise as an SMS for the student.
     *
     * @param student the student to notify
     * @param grade the published grade
     */
    @Override
    public void gradePublished(Student student, Grade grade) {
        LOGGER.info("[SMS] {} : Votre note pour « {} » est disponible : {}/20.",
                student.phone(), grade.exerciseTitle(), grade.gradeOutOf20().toPlainString().replace('.', ','));
    }
}
