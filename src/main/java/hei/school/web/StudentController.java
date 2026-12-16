package hei.school.web;

import java.util.List;

import hei.school.domain.Transcript;
import hei.school.service.StudentService;
import hei.school.service.TranscriptService;
import hei.school.web.dto.StudentSummary;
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
        return studentService.list().stream().map(StudentSummary::from).toList();
    }

    @GetMapping("/students/{id}/transcript")
    public ResponseEntity<TranscriptResponse> transcript(@PathVariable long id) {
        Transcript transcript = transcriptService.build(id);
        return ResponseEntity.ok(TranscriptResponse.from(transcript));
    }
}
