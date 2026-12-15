package hei.school.notification;

import hei.school.domain.Grade;
import hei.school.domain.Student;
import hei.school.service.GradeNotifier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Notifies a student of a published grade by email.
 *
 * <p>This component owns the content of the email and the mail server it talks to. A mail server
 * that is down is logged but does not fail the grading: the grade is already saved.
 */
@Component
@Order(1)
public class EmailGradeNotifier implements GradeNotifier {

    private static final Logger LOGGER = LoggerFactory.getLogger(EmailGradeNotifier.class);

    private static final String SENDER = "notes@kilasy.test";

    private final JavaMailSender mailSender;

    public EmailGradeNotifier(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    /**
     * Sends the grade of an exercise to the student.
     *
     * @param student the student to notify
     * @param grade the published grade
     */
    @Override
    public void gradePublished(Student student, Grade grade) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(SENDER);
        message.setTo(student.email());
        message.setSubject("Kilasy : nouvelle note pour " + grade.exerciseTitle());
        message.setText(bodyOf(student, grade));

        try {
            mailSender.send(message);
            LOGGER.info("Email de note envoyé à {}", student.email());
        } catch (MailException mailFailure) {
            // The grade is saved: a failing notification must not fail the grading.
            LOGGER.warn("Email de note non envoyé à {} : {}", student.email(), mailFailure.getMessage());
        }
    }

    private String bodyOf(Student student, Grade grade) {
        StringBuilder body = new StringBuilder()
                .append("Bonjour ").append(student.firstName()).append(",\n\n")
                .append("Ta note pour « ").append(grade.exerciseTitle()).append(" » est disponible : ")
                .append(grade.gradeOutOf20()).append("/20.\n");
        if (grade.feedback() != null && !grade.feedback().isBlank()) {
            body.append("\nCommentaire de l'enseignant : ").append(grade.feedback()).append('\n');
        }
        return body.append("\nL'équipe Kilasy").toString();
    }
}
