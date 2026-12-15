package hei.school.domain;

import java.math.BigDecimal;

/**
 * The points given by the teacher are outside the scale of the exercise.
 */
public class InvalidGradeException extends RuntimeException {

    public InvalidGradeException(BigDecimal maxPoints) {
        super("Les points doivent être entre 0 et " + maxPoints.doubleValue());
    }
}
