package hei.school;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns the technical failures of the JSON reader into the error body of the API.
 *
 * <p>A body that cannot be read is a mistake of the client, not a failure of the server: it is
 * answered with a 400 and the same error body as the other rejections.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> onUnreadableBody(HttpMessageNotReadableException unreadableBody) {
        LOGGER.warn("Corps de requête illisible : {}", unreadableBody.getMessage());
        return ResponseEntity.badRequest().body(new ErrorResponse("Le corps de la requête est invalide"));
    }
}
