package hei.school.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The grading rules of Kilasy.
 *
 * <p>This class is the single source of truth of the grade: it holds the scale of the grades (20)
 * and the only rounding rule of the application (half-up to one decimal). It is pure: no database,
 * no clock, no mail, no output.
 */
public final class Grades {

    /** The scale of the grades: a grade is always expressed out of 20. */
    public static final BigDecimal GRADE_SCALE = new BigDecimal("20");

    /** Number of decimals of a grade. */
    public static final int DECIMALS = 1;

    /** The only rounding rule of the application. */
    public static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

    private Grades() {
    }

    /**
     * Converts the points of an exercise into a grade out of 20, rounded half-up to one decimal.
     *
     * @param rawPoints the points given by the teacher, on the scale of the exercise
     * @param maxPoints the scale of the exercise, strictly positive
     * @return the grade out of 20
     * @throws IllegalArgumentException if the scale is not strictly positive or the points are negative
     */
    public static BigDecimal gradeOutOf20(BigDecimal rawPoints, BigDecimal maxPoints) {
        if (maxPoints == null || maxPoints.signum() <= 0) {
            throw new IllegalArgumentException("Le barème doit être strictement positif");
        }
        if (rawPoints == null || rawPoints.signum() < 0) {
            throw new IllegalArgumentException("Les points ne peuvent pas être négatifs");
        }
        return rawPoints.multiply(GRADE_SCALE).divide(maxPoints, DECIMALS, ROUNDING);
    }

    /**
     * Applies a late penalty to a grade and rounds the result half-up to one decimal.
     *
     * @param grade the grade out of 20, before the penalty
     * @param penaltyRate the share of the grade that is lost, between 0 and 1
     * @return the penalized grade out of 20
     * @throws IllegalArgumentException if the penalty rate is outside [0, 1]
     */
    public static BigDecimal applyPenalty(BigDecimal grade, BigDecimal penaltyRate) {
        if (grade == null) {
            throw new IllegalArgumentException("La note ne peut pas être absente");
        }
        if (penaltyRate == null || penaltyRate.signum() < 0 || penaltyRate.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("Le taux de pénalité doit être compris entre 0 et 1");
        }
        return grade.multiply(BigDecimal.ONE.subtract(penaltyRate)).setScale(DECIMALS, ROUNDING);
    }
}
