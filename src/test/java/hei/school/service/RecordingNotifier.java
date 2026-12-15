package hei.school.service;

import java.util.ArrayList;
import java.util.List;

import hei.school.domain.Grade;
import hei.school.domain.Student;

/**
 * A notifier that keeps the notifications instead of sending them.
 *
 * <p>It replaces the mail server in the tests of the grading rules.
 */
public class RecordingNotifier implements GradeNotifier {

    private final List<Notification> notifications = new ArrayList<>();

    @Override
    public void gradePublished(Student student, Grade grade) {
        notifications.add(new Notification(student, grade));
    }

    /**
     * The notifications that were recorded.
     *
     * @return the notifications, in the order they were made
     */
    public List<Notification> notifications() {
        return List.copyOf(notifications);
    }

    /**
     * A notification that was recorded.
     *
     * @param student the notified student
     * @param grade the published grade
     */
    public record Notification(Student student, Grade grade) {
    }
}
