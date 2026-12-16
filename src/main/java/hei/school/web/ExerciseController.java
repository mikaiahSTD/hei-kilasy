package hei.school.web;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import hei.school.domain.Exercise;
import hei.school.domain.ExerciseStart;
import hei.school.service.ExerciseService;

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

    /**
     * The body of the creation of an exercise.
     *
     * @param title the title of the exercise, mandatory
     * @param description the description of the exercise
     * @param deadline the deadline, written as AAAA-MM-JJ
     * @param durationMinutes the duration of a timed exercise, in minutes
     * @param maxPoints the scale of the exercise, 20 by default
     * @param teacherId the teacher who owns the exercise
     */
    public record ExerciseRequest(
            @NotBlank(message = "Le titre est obligatoire") String title,
            String description,
            @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "L'échéance doit être au format AAAA-MM-JJ")
            String deadline,
            @Positive(message = "La durée doit être positive") Integer durationMinutes,
            @Positive(message = "Le barème doit être positif") Double maxPoints,
            Long teacherId) {
    }

    /**
     * The body of an exercise, as the API publishes it.
     */
    public record ExerciseResponse(
            Long id,
            Long teacherId,
            String title,
            String description,
            double maxPoints,
            LocalDate deadline,
            Integer durationMinutes) {
    }

    /**
     * The body returned by the creation of an exercise.
     */
    public record ExerciseCreatedResponse(
            Long id,
            String title,
            double maxPoints,
            LocalDate deadline,
            Integer durationMinutes) {
    }

    /**
     * The body of the start of a timed exercise.
     */
    public record ExerciseStartRequest(
            @NotNull(message = "studentId est obligatoire") Long studentId) {
    }

    /**
     * The body returned by the start of a timed exercise.
     */
    public record ExerciseStartResponse(
            long exerciseId,
            long studentId,
            LocalDateTime startedAt,
            int durationMinutes,
            LocalDateTime endsAt) {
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
