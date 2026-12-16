package hei.school.web;

import hei.school.domain.DuplicateSubmissionException;
import hei.school.domain.ExerciseNotFoundException;
import hei.school.domain.ExerciseNotStartedException;
import hei.school.domain.ExerciseNotTimedException;
import hei.school.domain.ExerciseTimeExpiredException;
import hei.school.domain.InvalidGradeException;
import hei.school.domain.InvalidRequestException;
import hei.school.domain.StudentNotFoundException;
import java.util.Objects;

import hei.school.domain.SubmissionNotFoundException;
import hei.school.web.dto.ErrorResponse;

import lombok.extern.slf4j.Slf4j;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns the failures of the application into the error body of the API.
 *
 * <p>A failure that the user can fix (a missing field, a submission that does not exist) is
 * answered with the status code that describes it. A body that cannot be read is a mistake of the
 * client, not a failure of the server. Any other failure is logged with its cause and answered
 * with a generic message that exposes no internal detail.
 */
@Slf4j
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> onUnreadableBody(HttpMessageNotReadableException unreadableBody) {
        log.warn("Corps de requête illisible : {}", unreadableBody.getMessage());
        return ResponseEntity.badRequest().body(new ErrorResponse("Le corps de la requête est invalide"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> onInvalidBody(MethodArgumentNotValidException invalidBody) {
        String message = invalidBody.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getDefaultMessage())
                .filter(Objects::nonNull)
                .findFirst()
                .orElse("Requête invalide");
        return ResponseEntity.badRequest().body(new ErrorResponse(message));
    }

    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<ErrorResponse> onInvalidRequest(InvalidRequestException invalidRequest) {
        return ResponseEntity.badRequest().body(new ErrorResponse(invalidRequest.getMessage()));
    }

    @ExceptionHandler(InvalidGradeException.class)
    public ResponseEntity<ErrorResponse> onInvalidGrade(InvalidGradeException invalidGrade) {
        return ResponseEntity.badRequest().body(new ErrorResponse(invalidGrade.getMessage()));
    }

    @ExceptionHandler(ExerciseNotTimedException.class)
    public ResponseEntity<ErrorResponse> onExerciseNotTimed(ExerciseNotTimedException notTimed) {
        log.warn("Exercice {} sans compte à rebours", notTimed.exerciseId());
        return ResponseEntity.badRequest().body(new ErrorResponse(notTimed.getMessage()));
    }

    @ExceptionHandler(SubmissionNotFoundException.class)
    public ResponseEntity<ErrorResponse> onUnknownSubmission(SubmissionNotFoundException unknownSubmission) {
        log.warn("Soumission {} introuvable", unknownSubmission.submissionId());
        return ResponseEntity.status(404).body(new ErrorResponse(unknownSubmission.getMessage()));
    }

    @ExceptionHandler(StudentNotFoundException.class)
    public ResponseEntity<ErrorResponse> onUnknownStudent(StudentNotFoundException unknownStudent) {
        log.warn("Étudiant {} introuvable", unknownStudent.studentId());
        return ResponseEntity.status(404).body(new ErrorResponse(unknownStudent.getMessage()));
    }

    @ExceptionHandler(ExerciseNotFoundException.class)
    public ResponseEntity<ErrorResponse> onUnknownExercise(ExerciseNotFoundException unknownExercise) {
        log.warn("Exercice {} introuvable", unknownExercise.exerciseId());
        return ResponseEntity.status(404).body(new ErrorResponse(unknownExercise.getMessage()));
    }

    @ExceptionHandler(DuplicateSubmissionException.class)
    public ResponseEntity<ErrorResponse> onDuplicateSubmission(DuplicateSubmissionException duplicate) {
        return ResponseEntity.status(409).body(new ErrorResponse(duplicate.getMessage()));
    }

    @ExceptionHandler(ExerciseNotStartedException.class)
    public ResponseEntity<ErrorResponse> onExerciseNotStarted(ExerciseNotStartedException notStarted) {
        return ResponseEntity.status(422).body(new ErrorResponse(notStarted.getMessage()));
    }

    @ExceptionHandler(ExerciseTimeExpiredException.class)
    public ResponseEntity<ErrorResponse> onExpiredExercise(ExerciseTimeExpiredException expired) {
        return ResponseEntity.status(422).body(new ErrorResponse(expired.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> onUnexpectedFailure(Exception unexpectedFailure) {
        log.error("Échec inattendu lors du traitement de la requête", unexpectedFailure);
        return ResponseEntity.status(500).body(new ErrorResponse("Erreur interne du serveur"));
    }
}
