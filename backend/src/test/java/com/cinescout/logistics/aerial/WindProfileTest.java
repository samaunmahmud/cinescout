package com.cinescout.logistics.aerial;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.within;

/**
 * The expected speeds here were checked against an independent implementation: NumPy's own {@code np.interp}
 * applied over the natural logarithm of height, which clamps outside its range exactly as the "hold the nearest
 * reported level" rule does. All 88 combinations of the cases below against heights from 1 m to 250 m agreed to
 * nine decimal places.
 */
class WindProfileTest {

    private static final Double[] RISING = {12.0, 20.0, 23.0, 26.0};
    private static final Double[] BREEZE = {7.3, 15.8, 17.1, 19.4};

    @Test
    void aHeightOnAReportedLevelIsThatLevelsOwnSpeed() {
        assertThat(WindProfile.at(RISING, 10)).isEqualTo(12.0);
        assertThat(WindProfile.at(RISING, 80)).isEqualTo(20.0);
        assertThat(WindProfile.at(RISING, 120)).isEqualTo(23.0);
        assertThat(WindProfile.at(RISING, 180)).isEqualTo(26.0);
    }

    @Test
    void betweenTwoLevelsTheSpeedIsInterpolatedOnTheLogarithmOfHeight() {
        assertThat(WindProfile.at(RISING, 25)).isCloseTo(15.525141586, within(1e-9));
        assertThat(WindProfile.at(RISING, 50)).isCloseTo(18.191808253, within(1e-9));
        assertThat(WindProfile.at(RISING, 100)).isCloseTo(21.651019140, within(1e-9));
        assertThat(WindProfile.at(RISING, 150)).isCloseTo(24.651019140, within(1e-9));
        assertThat(WindProfile.at(BREEZE, 100)).isCloseTo(16.515441627, within(1e-9));
    }

    @Test
    void theInterpolatedSpeedSitsAboveTheStraightLineBetweenTheLevels() {
        // Wind climbs fastest near the ground, so a log profile is above a straight line in the lower half of a
        // band. At 45 m, halfway between 10 m and 80 m by height, a straight line would give 16 km/h.
        double straightLine = 12 + (20 - 12) * (45.0 - 10) / (80 - 10);
        assertThat(WindProfile.at(RISING, 45)).isGreaterThan(straightLine);
    }

    @Test
    void theShotHeightThatMattersIsMuchWindierThanTheTenMetreFigureACrewWouldRead() {
        // The point of the whole thing: at 100 m this aircraft meets about 1.8 times the wind a weather app shows.
        assertThat(WindProfile.at(RISING, 100) / RISING[0]).isCloseTo(1.80, within(0.01));
    }

    @Test
    void belowTheLowestReportedLevelThatLevelIsHeldRatherThanExtrapolatedDown() {
        assertThat(WindProfile.at(RISING, 1)).isEqualTo(12.0);
        assertThat(WindProfile.at(RISING, 5)).isEqualTo(12.0);
    }

    @Test
    void aboveTheHighestReportedLevelThatLevelIsHeld() {
        assertThat(WindProfile.at(RISING, 250)).isEqualTo(26.0);
    }

    @Test
    void aMissingLevelIsSkippedAndTheBandWidens() {
        Double[] onlyEnds = {11.0, null, null, 25.0};
        assertThat(WindProfile.at(onlyEnds, 100)).isCloseTo(22.152956783, within(1e-9));
        assertThat(WindProfile.at(onlyEnds, 120)).isCloseTo(23.036061798, within(1e-9));
    }

    @Test
    void aMissingLowestLevelMeansTheNextOneIsHeldBelowIt() {
        Double[] noSurface = {null, 14.0, 16.0, 18.0};
        assertThat(WindProfile.at(noSurface, 10)).isEqualTo(14.0);
        assertThat(WindProfile.at(noSurface, 40)).isEqualTo(14.0);
    }

    @Test
    void anHourWithNoLevelAtAllHasNoSpeed() {
        assertThat(WindProfile.at(new Double[]{null, null, null, null}, 100)).isNull();
    }

    @Test
    void stillAirStaysStill() {
        assertThat(WindProfile.at(new Double[]{0.0, 0.0, 0.0, 0.0}, 100)).isEqualTo(0.0);
    }

    @Test
    void anImpossibleHeightOrSpeedIsRefusedRatherThanGuessedAt() {
        assertThatIllegalArgumentException().isThrownBy(() -> WindProfile.at(RISING, 0));
        assertThatIllegalArgumentException().isThrownBy(() -> WindProfile.at(RISING, -5));
        assertThatIllegalArgumentException().isThrownBy(() -> WindProfile.at(RISING, Double.NaN));
        assertThatIllegalArgumentException().isThrownBy(() -> WindProfile.at(new Double[]{-1.0, 2.0, 3.0, 4.0}, 50));
        assertThatIllegalArgumentException().isThrownBy(() -> WindProfile.at(new Double[]{1.0, 2.0}, 50));
        assertThatIllegalArgumentException().isThrownBy(() -> WindProfile.at(null, 50));
    }

    @Test
    void theGustAtHeightCarriesTheSurfaceGustFactorUp() {
        // 30 km/h gusting 45 at 10 m is a factor of 1.5; at a height where the mean is 40, that is 60.
        assertThat(WindProfile.gustAt(30.0, 45.0, 40.0)).isCloseTo(60.0, within(1e-9));
    }

    @Test
    void aGustBelowTheMeanIsNotTreatedAsAGust() {
        assertThat(WindProfile.gustAt(30.0, 28.0, 40.0)).isEqualTo(40.0);
    }

    @Test
    void theGustCannotBeDerivedWithoutASurfaceWindToCompareItTo() {
        assertThat(WindProfile.gustAt(0.0, 12.0, 20.0)).isNull();
        assertThat(WindProfile.gustAt(null, 12.0, 20.0)).isNull();
        assertThat(WindProfile.gustAt(10.0, null, 20.0)).isNull();
        assertThat(WindProfile.gustAt(10.0, 12.0, null)).isNull();
    }
}
