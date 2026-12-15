package hei.school.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;

import hei.school.domain.Exercise;
import hei.school.domain.ExerciseNotFoundException;
import hei.school.domain.ExerciseNotTimedException;
import hei.school.domain.ExerciseStart;
import hei.school.domain.InvalidRequestException;
import hei.school.domain.StudentNotFoundException;
import hei.school.persistence.JdbcExerciseRepository;
import hei.school.persistence.JdbcStudentRepository;

import org.springframework.stereotype.Service;

/**
 * The exercise rules of the school.
 *
 * <p>A teacher publishes the exercises and a student starts the timed ones. The countdown of a
 * timed exercise is kept by the service: starting it twice keeps the first start.
 */
@Service
public class ExerciseService {

    private static final double DEFAULT_MAX_POINTS = 20;
    private static final long DEFAULT_TEACHER_ID = 1;

    private final JdbcExerciseRepository exerciseRepository;
    private final JdbcStudentRepository studentRepository;

    public ExerciseService(JdbcExerciseRepository exerciseRepository, JdbcStudentRepository studentRepository) {
        this.exerciseRepository = exerciseRepository;
        this.studentRepository = studentRepository;
    }

    /**
     * Lists the exercises of the school, the closest deadline first.
     *
     * @return the exercises
     */
    public List<Exercise> list() {
        return exerciseRepository.findAll();
    }

    /**
     * Reads an exercise.
     *
     * @param exerciseId the exercise to read
     * @return the exercise
     * @throws ExerciseNotFoundException when the exercise does not exist
     */
    public Exercise read(long exerciseId) {
        return exerciseRepository.findById(exerciseId)
                .orElseThrow(() -> new ExerciseNotFoundException(exerciseId));
    }

    /**
     * Publishes an exercise.
     *
     * @param title the title of the exercise, mandatory
     * @param description the description of the exercise
     * @param deadline the deadline, written as AAAA-MM-JJ
     * @param durationMinutes the duration of a timed exercise, in minutes
     * @param maxPoints the scale of the exercise, 20 by default
     * @param teacherId the teacher who owns the exercise
     * @return the published exercise
     * @throws InvalidRequestException when the exercise is not complete or not valid
     */
    public Exercise create(String title, String description, String deadline, Integer durationMinutes,
                           Double maxPoints, Long teacherId) {
        if (title == null || title.trim().isEmpty()) {
            throw new InvalidRequestException("Le titre est obligatoire");
        }
        if (deadline == null && durationMinutes == null) {
            throw new InvalidRequestException(
                    "Il faut une échéance (format AAAA-MM-JJ), une durée en minutes, ou les deux");
        }
        LocalDate parsedDeadline = parseDeadline(deadline);
        if (durationMinutes != null && durationMinutes <= 0) {
            throw new InvalidRequestException("La durée doit être positive");
        }
        BigDecimal scale = maxPoints == null ? BigDecimal.valueOf(DEFAULT_MAX_POINTS) : BigDecimal.valueOf(maxPoints);
        if (scale.signum() <= 0) {
            throw new InvalidRequestException("Le barème doit être positif");
        }
        // TODO: get the logged-in teacher once authentication exists
        long owner = teacherId == null ? DEFAULT_TEACHER_ID : teacherId;

        long exerciseId = exerciseRepository.insert(owner, title, description, scale, parsedDeadline,
                durationMinutes);
        return new Exercise(exerciseId, owner, title, description, scale, parsedDeadline, durationMinutes);
    }

    /**
     * Starts a timed exercise for a student.
     *
     * <p>Starting an exercise that is already started keeps the first start.
     *
     * @param exerciseId the timed exercise
     * @param studentId the student who starts it
     * @return the countdown of the exercise
     * @throws InvalidRequestException when the request does not carry a student
     * @throws ExerciseNotFoundException when the exercise does not exist
     * @throws ExerciseNotTimedException when the exercise has no countdown
     * @throws StudentNotFoundException when the student does not exist
     */
    public ExerciseStart start(long exerciseId, Long studentId) {
        if (studentId == null) {
            throw new InvalidRequestException("studentId est obligatoire");
        }
        Exercise exercise = read(exerciseId);
        Integer durationMinutes = exercise.durationMinutes();
        if (durationMinutes == null) {
            throw new ExerciseNotTimedException(exerciseId);
        }
        if (!studentRepository.existsById(studentId)) {
            throw new StudentNotFoundException(studentId);
        }

        Optional<LocalDateTime> firstStart = exerciseRepository.findStart(exerciseId, studentId);
        if (firstStart.isPresent()) {
            return new ExerciseStart(exerciseId, studentId, firstStart.get(), durationMinutes,
                    firstStart.get().plusMinutes(durationMinutes), false);
        }

        LocalDateTime startedAt = LocalDateTime.now();
        exerciseRepository.recordStart(exerciseId, studentId, startedAt);
        return new ExerciseStart(exerciseId, studentId, startedAt, durationMinutes,
                startedAt.plusMinutes(durationMinutes), true);
    }

    private LocalDate parseDeadline(String deadline) {
        if (deadline == null) {
            return null;
        }
        LocalDate parsedDeadline;
        try {
            parsedDeadline = LocalDate.parse(deadline);
        } catch (DateTimeParseException malformedDeadline) {
            throw new InvalidRequestException("L'échéance doit être au format AAAA-MM-JJ");
        }
        if (parsedDeadline.isBefore(LocalDate.now())) {
            throw new InvalidRequestException("L'échéance doit être dans le futur");
        }
        return parsedDeadline;
    }
}
