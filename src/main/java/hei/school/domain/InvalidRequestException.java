package hei.school.domain;

/**
 * The request does not carry the information the operation needs.
 *
 * <p>The message is written for the user of the API and says what is missing or wrong.
 */
public class InvalidRequestException extends RuntimeException {

    public InvalidRequestException(String message) {
        super(message);
    }
}
