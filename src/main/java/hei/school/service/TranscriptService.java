package hei.school.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import hei.school.domain.Exercise;
import hei.school.domain.Grades;
import hei.school.domain.Lateness;
import hei.school.domain.Student;
import hei.school.domain.StudentExercise;
import hei.school.domain.StudentNotFoundException;
import hei.school.domain.Submission;
import hei.school.domain.Transcript;
import hei.school.domain.TranscriptEntry;
import hei.school.persistence.JdbcStudentRepository;
import hei.school.persistence.JdbcTranscriptRepository;

import org.springframework.stereotype.Service;

/**
 * The transcript of a student: what the student did with every exercise of the school.
 */
@Service
public class TranscriptService {

    private static final int AVERAGE_DECIMALS = 2;

    private final JdbcTranscriptRepository transcriptRepository;
    private final JdbcStudentRepository studentRepository;

    public TranscriptService(JdbcTranscriptRepository transcriptRepository, JdbcStudentRepository studentRepository) {
        this.transcriptRepository = transcriptRepository;
        this.studentRepository = studentRepository;
    }

    /**
     * Builds the transcript of a student.
     *
     * @param studentId the student whose transcript is built
     * @return the transcript, with one line per exercise of the school
     * @throws StudentNotFoundException when the student does not exist
     */
    public Transcript build(long studentId) {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new StudentNotFoundException(studentId));

        List<TranscriptEntry> entries = new ArrayList<>();
        BigDecimal totalGrade = BigDecimal.ZERO;
        int gradedCount = 0;
        for (StudentExercise studentExercise : transcriptRepository.findByStudent(studentId)) {
            TranscriptEntry entry = entryOf(studentExercise);
            entries.add(entry);
            if (entry.grade() != null) {
                totalGrade = totalGrade.add(entry.grade());
                gradedCount++;
            }
        }

        return new Transcript(
                student.reference(),
                student.fullName(),
                student.email(),
                student.cohort(),
                entries,
                gradedCount == 0 ? null
                        : totalGrade.divide(BigDecimal.valueOf(gradedCount), AVERAGE_DECIMALS, RoundingMode.HALF_UP));
    }

    private TranscriptEntry entryOf(StudentExercise studentExercise) {
        Exercise exercise = studentExercise.exercise();
        if (studentExercise.submission().isEmpty()) {
            String status = exercise.deadline() != null && exercise.deadline().isBefore(LocalDate.now())
                    ? "NON RENDU" : "À RENDRE";
            return new TranscriptEntry(exercise.title(), exercise.deadline(), exercise.durationMinutes(), null, null,
                    null, status, null, null);
        }

        Submission submission = studentExercise.submission().get();
        boolean late = Lateness.isLate(exercise.deadline(), submission.submittedAt());
        Long timeUsedMinutes = timeUsedMinutes(exercise, studentExercise, submission);
        if (submission.rawPoints() == null) {
            return new TranscriptEntry(exercise.title(), exercise.deadline(), exercise.durationMinutes(),
                    submission.submittedAt(), late, timeUsedMinutes, "EN ATTENTE DE CORRECTION", null, null);
        }

        BigDecimal grade = Grades.applyPenalty(
                Grades.gradeOutOf20(submission.rawPoints(), exercise.maxPoints()),
                Lateness.penaltyRate(exercise.deadline(), submission.submittedAt()));
        return new TranscriptEntry(exercise.title(), exercise.deadline(), exercise.durationMinutes(),
                submission.submittedAt(), late, timeUsedMinutes, "CORRIGÉ", grade, submission.feedback());
    }

    private Long timeUsedMinutes(Exercise exercise, StudentExercise studentExercise, Submission submission) {
        if (exercise.durationMinutes() == null || studentExercise.startedAt().isEmpty()) {
            return null;
        }
        return Duration.between(studentExercise.startedAt().get(), submission.submittedAt()).toMinutes();
    }
}
