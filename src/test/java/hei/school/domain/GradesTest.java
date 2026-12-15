package hei.school.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests of the grading rules, without any database nor Spring context.
 */
class GradesTest {

    @Test
    @DisplayName("the points of the exercise are converted into a grade out of 20")
    void convertsPointsIntoAGradeOutOf20() {
        assertThat(Grades.gradeOutOf20(new BigDecimal("16"), new BigDecimal("20")))
                .isEqualByComparingTo("16.0");
        assertThat(Grades.gradeOutOf20(new BigDecimal("8.5"), new BigDecimal("10")))
                .isEqualByComparingTo("17.0");
        assertThat(Grades.gradeOutOf20(new BigDecimal("40"), new BigDecimal("40")))
                .isEqualByComparingTo("20.0");
    }

    @Test
    @DisplayName("27.5 points out of 40 give a grade of 13.8")
    void roundsHalfUpToOneDecimal() {
        assertThat(Grades.gradeOutOf20(new BigDecimal("27.5"), new BigDecimal("40")))
                .isEqualByComparingTo("13.8");
    }

    @Test
    @DisplayName("a grade is rounded half-up, not truncated")
    void roundsUpInsteadOfTruncating() {
        // 0.05 rounded to one decimal: 0.1 with half-up, 0.0 with a truncation.
        assertThat(Grades.gradeOutOf20(new BigDecimal("1"), new BigDecimal("400")))
                .isEqualByComparingTo("0.1");
    }

    @Test
    @DisplayName("a grade without points is zero")
    void acceptsZeroPoints() {
        assertThat(Grades.gradeOutOf20(BigDecimal.ZERO, new BigDecimal("20")))
                .isEqualByComparingTo("0.0");
    }

    @Test
    @DisplayName("a scale of zero or less is refused")
    void refusesAnInvalidScale() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Grades.gradeOutOf20(new BigDecimal("10"), BigDecimal.ZERO))
                .withMessage("Le barème doit être strictement positif");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Grades.gradeOutOf20(new BigDecimal("10"), new BigDecimal("-20")))
                .withMessage("Le barème doit être strictement positif");
    }

    @Test
    @DisplayName("negative points are refused")
    void refusesNegativePoints() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Grades.gradeOutOf20(new BigDecimal("-1"), new BigDecimal("20")))
                .withMessage("Les points ne peuvent pas être négatifs");
    }

    @Test
    @DisplayName("the late penalty removes a share of the grade")
    void appliesTheLatePenalty() {
        assertThat(Grades.applyPenalty(new BigDecimal("16.0"), new BigDecimal("0.1")))
                .isEqualByComparingTo("14.4");
        assertThat(Grades.applyPenalty(new BigDecimal("16.0"), new BigDecimal("0.3")))
                .isEqualByComparingTo("11.2");
        assertThat(Grades.applyPenalty(new BigDecimal("16.0"), new BigDecimal("0.5")))
                .isEqualByComparingTo("8.0");
    }

    @Test
    @DisplayName("a grade without penalty is unchanged")
    void keepsTheGradeWithoutPenalty() {
        assertThat(Grades.applyPenalty(new BigDecimal("13.8"), BigDecimal.ZERO))
                .isEqualByComparingTo("13.8");
    }

    @Test
    @DisplayName("the penalized grade is rounded half-up to one decimal")
    void roundsThePenalizedGradeHalfUp() {
        // 13.8 - 10 % = 12.42, rounded to 12.4.
        assertThat(Grades.applyPenalty(new BigDecimal("13.8"), new BigDecimal("0.1")))
                .isEqualByComparingTo("12.4");
        // 12.5 - 10 % = 11.25, rounded to 11.3.
        assertThat(Grades.applyPenalty(new BigDecimal("12.5"), new BigDecimal("0.1")))
                .isEqualByComparingTo("11.3");
    }

    @Test
    @DisplayName("a penalty rate outside [0, 1] is refused")
    void refusesAnInvalidPenaltyRate() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Grades.applyPenalty(new BigDecimal("16.0"), new BigDecimal("-0.1")))
                .withMessage("Le taux de pénalité doit être compris entre 0 et 1");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Grades.applyPenalty(new BigDecimal("16.0"), new BigDecimal("1.1")))
                .withMessage("Le taux de pénalité doit être compris entre 0 et 1");
    }
}
