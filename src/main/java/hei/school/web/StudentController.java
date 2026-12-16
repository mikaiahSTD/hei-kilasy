package hei.school.web;

import java.util.List;

import hei.school.domain.Transcript;
import hei.school.domain.TranscriptEntry;
import hei.school.service.StudentService;
import hei.school.service.TranscriptService;
import hei.school.web.dto.StudentSummary;
import hei.school.web.dto.TranscriptLineResponse;
import hei.school.web.dto.TranscriptResponse;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * The HTTP side of the students: the list of the students and the transcript of one of them.
 */
@RestController
public class StudentController {

    private final StudentService studentService;
    private final TranscriptService transcriptService;

    public StudentController(StudentService studentService, TranscriptService transcriptService) {
        this.studentService = studentService;
        this.transcriptService = transcriptService;
    }

    @GetMapping("/students")
    public List<StudentSummary> list() {
        return studentService.list().stream()
                .map(student -> new StudentSummary(
                        student.id(),
                        student.reference(),
                        student.fullName(),
                        student.email(),
                        student.phone(),
                        student.cohort()))
                .toList();
    }

    @GetMapping("/students/{id}/transcript")
    public ResponseEntity<TranscriptResponse> transcript(@PathVariable long id) {
        Transcript transcript = transcriptService.build(id);

        return ResponseEntity.ok(new TranscriptResponse(
                transcript.reference(),
                transcript.student(),
                transcript.email(),
                transcript.cohort(),
                transcript.exercises().stream().map(this::lineOf).toList(),
                transcript.average()));
    }

    private TranscriptLineResponse lineOf(TranscriptEntry entry) {
        return new TranscriptLineResponse(
                entry.exercise(),
                entry.deadline(),
                entry.durationMinutes(),
                entry.submittedAt(),
                entry.late(),
                entry.timeUsedMinutes(),
                entry.status(),
                entry.grade(),
                entry.feedback());
    }
}
