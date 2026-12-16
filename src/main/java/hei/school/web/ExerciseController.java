package hei.school.web;

import java.util.List;

import jakarta.validation.Valid;

import hei.school.domain.Exercise;
import hei.school.domain.ExerciseStart;
import hei.school.service.ExerciseService;
import hei.school.web.dto.ExerciseCreatedResponse;
import hei.school.web.dto.ExerciseRequest;
import hei.school.web.dto.ExerciseResponse;
import hei.school.web.dto.ExerciseStartRequest;
import hei.school.web.dto.ExerciseStartResponse;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The HTTP side of the exercises: a teacher publishes them, a student starts the timed ones.
 */
@RestController
public class ExerciseController {

    private final ExerciseService exerciseService;

    public ExerciseController(ExerciseService exerciseService) {
        this.exerciseService = exerciseService;
    }

    @GetMapping("/exercises")
    public List<ExerciseResponse> list() {
        return exerciseService.list().stream().map(this::responseOf).toList();
    }

    @GetMapping("/exercises/{id}")
    public ResponseEntity<ExerciseResponse> get(@PathVariable long id) {
        return ResponseEntity.ok(responseOf(exerciseService.read(id)));
    }

    @PostMapping("/exercises")
    public ResponseEntity<ExerciseCreatedResponse> create(@Valid @RequestBody ExerciseRequest request) {
        Exercise exercise = exerciseService.create(request.title(), request.description(), request.deadline(),
                request.durationMinutes(), request.maxPoints(), request.teacherId());

        return ResponseEntity.status(201).body(new ExerciseCreatedResponse(
                exercise.id(), exercise.title(), exercise.maxPoints().doubleValue(), exercise.deadline(),
                exercise.durationMinutes()));
    }

    @PostMapping("/exercises/{id}/start")
    public ResponseEntity<ExerciseStartResponse> start(@PathVariable long id,
                                                       @Valid @RequestBody ExerciseStartRequest request) {
        ExerciseStart start = exerciseService.start(id, request.studentId());

        return ResponseEntity.status(start.newlyStarted() ? 201 : 200).body(new ExerciseStartResponse(
                start.exerciseId(), start.studentId(), start.startedAt(), start.durationMinutes(), start.endsAt()));
    }

    private ExerciseResponse responseOf(Exercise exercise) {
        return new ExerciseResponse(
                exercise.id(),
                exercise.teacherId(),
                exercise.title(),
                exercise.description(),
                exercise.maxPoints().doubleValue(),
                exercise.deadline(),
                exercise.durationMinutes());
    }
}
