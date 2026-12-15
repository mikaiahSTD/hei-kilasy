package hei.school.web;

/**
 * The body returned by the API when a request is rejected.
 *
 * @param error the reason of the rejection, written for the user
 */
public record ErrorResponse(String error) {
}
